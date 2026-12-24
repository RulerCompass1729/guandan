/** Replays saved practice rounds through the real rules and prints them for review. */
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { type Card, RANK_NAMES, wild } from '../src/cards.js';
import { move, type Game, type Turn } from '../src/game.js';
import { decide, type Decision } from '../src/policy.js';
import { observe, type RoundRecord } from '../src/local-game.js';

const SUIT_MARKS: Record<string, string> = { S: '♠', H: '♥', C: '♣', D: '♦', J: '' };
const SEAT_NAMES = ['你', '电脑2', '电脑3(队友)', '电脑4'];
const PLACES = ['头游', '二游', '三游', '末游'];
/** Fields the phone adds when it saves a round. */
export type SavedRound = RoundRecord & { app?: string; savedAt?: string };

export function cardText(card: Card): string {
  const rank = RANK_NAMES[card.rank] ?? String(card.rank);
  return SUIT_MARKS[card.suit] + rank;
}
function cardsText(cards: Card[]): string {
  const parts: string[] = [];
  for (const card of cards) parts.push(cardText(card));
  return parts.join(' ');
}
function give(hands: Card[][], from: number, to: number, card: Card): void {
  hands[from] = hands[from].filter(c => c.id !== card.id);
  hands[to].push(card);
}
function seatedGame(record: RoundRecord): Game {
  if (!record.deal) throw new Error('这副牌开始时还没有记录，无法重放');
  const hands: Card[][] = [];
  for (const hand of record.deal) hands.push([...hand]);
  for (const entry of record.tribute) {
    give(hands, entry.giver, entry.receiver, entry.card);
    if (entry.returned) give(hands, entry.receiver, entry.giver, entry.returned);
  }
  let first = 0;
  if (record.turns.length > 0) first = record.turns[0].seat;
  return {
    roundId: record.roundId, level: record.level, hands, turn: first, last: null, responders: [], finish: [],
    played: [], displays: [null, null, null, null], ply: 0, result: null, tribute: null, history: [],
  };
}
function sameIds(a: Card[], b: Card[]): boolean {
  if (a.length !== b.length) return false;
  const wanted = new Set<number>();
  for (const card of b) wanted.add(card.id);
  for (const card of a) if (!wanted.has(card.id)) return false;
  return true;
}
function decisionText(game: Game, seat: number, decision: Decision): string {
  if (!decision.ids) return '不要';
  const cards: Card[] = [];
  for (const id of decision.ids) {
    const card = game.hands[seat].find(c => c.id === id);
    if (card) cards.push(card);
  }
  return cardsText(cards);
}
/** What a card is worth in a play: its rank, and whether it is the wild level heart. */
function worth(card: Card, level: number): string {
  return card.rank + (wild(card, level) ? 'w' : '');
}
/**
 * The record keeps each hand sorted, not in dealt order, so the computer may pick another card of the same
 * rank; that is the same play. Only a different pattern, rank or use of a wild card counts as a change.
 */
function sameChoice(turn: Turn, decision: Decision, hand: Card[], level: number): boolean {
  if (!turn.pattern) return decision.ids === null;
  if (!decision.ids || decision.patternId !== turn.pattern.id) return false;
  const recorded: string[] = [];
  for (const card of turn.cards) recorded.push(worth(card, level));
  const current: string[] = [];
  for (const id of decision.ids) {
    const card = hand.find(c => c.id === id);
    if (card) current.push(worth(card, level));
  }
  return recorded.sort().join(',') === current.sort().join(',');
}
/** Throws when the record does not replay to its own ending. policy adds what today's computer would play. */
export function replay(record: SavedRound, policy = false): string[] {
  const lines: string[] = [];
  const level = RANK_NAMES[record.level] ?? String(record.level);
  lines.push(`第${record.round}副 ${record.roundId} · 打${level} · 难度 ${record.difficulty}` +
    (record.savedAt ? ` · ${record.savedAt}` : '') + (record.app ? ` · 版本 ${record.app}` : ''));
  const game = seatedGame(record);
  lines.push('发牌');
  for (let seat = 0; seat < 4; seat++) lines.push(`  ${SEAT_NAMES[seat]}：${cardsText(record.deal![seat])}`);
  for (const entry of record.tribute) {
    let line = `进贡：${SEAT_NAMES[entry.giver]} → ${SEAT_NAMES[entry.receiver]} ${cardText(entry.card)}`;
    if (entry.returned) line += `；还牌 ${cardText(entry.returned)}`;
    lines.push(line);
  }
  let trick = 0;
  for (let index = 0; index < record.turns.length; index++) {
    const turn = record.turns[index];
    if (turn.trick !== trick) {
      trick = turn.trick;
      lines.push(`— 第${trick}轮 —`);
    }
    let current: Decision | null = null;
    if (policy && turn.auto) current = decide(observe(game, turn.seat, false, record.difficulty));
    const differs = current !== null && !sameChoice(turn, current, game.hands[turn.seat], game.level);
    const currentText = current ? decisionText(game, turn.seat, current) : '';
    const ids: number[] = [];
    for (const card of turn.cards) ids.push(card.id);
    move(game, turn.seat, turn.pattern ? ids : null, turn.pattern?.id, turn.auto === true);
    const action = turn.pattern ? `${turn.pattern.name} ${cardsText(turn.cards)}` : '不要';
    const by = turn.seat === 0 && turn.auto ? '(代打)' : '';
    lines.push(`  #${index + 1} ${SEAT_NAMES[turn.seat]}${by} ${action}　剩${game.hands[turn.seat].length}张`);
    if (differs) lines.push(`      现在的电脑会出：${currentText}`);
  }
  for (let seat = 0; seat < 4; seat++) {
    if (!sameIds(game.hands[seat], record.hands[seat])) throw new Error(`重放后${SEAT_NAMES[seat]}的手牌和记录不一致`);
  }
  if (JSON.stringify(game.result) !== JSON.stringify(record.result)) throw new Error('重放结果和记录不一致');
  if (!record.result) {
    lines.push('这副没有打完');
  } else {
    const places: string[] = [];
    record.result.order.forEach((seat, place) => places.push(`${PLACES[place]} ${SEAT_NAMES[seat]}`));
    const side = record.result.winner === 0 ? '你和电脑3' : '电脑2和电脑4';
    lines.push(`结果：${places.join('，')}；${side}升${record.result.upgrade}级`);
  }
  for (let seat = 0; seat < 4; seat++) {
    if (game.hands[seat].length > 0) lines.push(`  ${SEAT_NAMES[seat]}剩：${cardsText(game.hands[seat])}`);
  }
  return lines;
}
/** One JSON object per line, as exported by the phone. */
export function parseRounds(text: string): SavedRound[] {
  const rounds: SavedRound[] = [];
  for (const line of text.split('\n')) {
    if (line.trim() !== '') rounds.push(JSON.parse(line));
  }
  return rounds;
}
function main(args: string[]): void {
  const file = args.find((value, index) => !value.startsWith('--') && args[index - 1] !== '--round');
  if (!file) {
    console.log('用法：node dist/tools/replay-log.js <导出的记录文件> [--round 序号或roundId] [--policy]');
    process.exitCode = 2;
    return;
  }
  const rounds = parseRounds(readFileSync(file, 'utf8'));
  const picked = args.includes('--round') ? args[args.indexOf('--round') + 1] : null;
  const policy = args.includes('--policy');
  rounds.forEach((record, index) => {
    if (picked !== null && picked !== String(index + 1) && picked !== record.roundId) return;
    console.log(`\n=== 记录 ${index + 1}/${rounds.length} ===`);
    if (!record.deal) {
      console.log(`跳过 ${record.roundId}：这一副在开始记录前已经开打，没有发牌，无法重放（记下了 ${record.turns.length} 手）`);
      return;
    }
    try {
      for (const line of replay(record, policy)) console.log(line);
    } catch (error) {
      console.log('无法重放：' + (error instanceof Error ? error.message : String(error)));
      process.exitCode = 1;
    }
  });
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main(process.argv.slice(2));
