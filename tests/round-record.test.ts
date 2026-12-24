import test from 'node:test';
import assert from 'node:assert/strict';
import { seeded, type Card } from '../src/cards.js';
import { newGame, move } from '../src/game.js';
import { decide } from '../src/policy.js';
import { dispatch, type RoundRecord } from '../src/local-game.js';
import { replay, parseRounds } from '../tools/replay-log.js';

const call = (input: unknown) => JSON.parse(dispatch(JSON.stringify(input)));
function idsOf(cards: Card[]): number[] {
  const ids: number[] = [];
  for (const card of cards) ids.push(card.id);
  return ids.sort((a, b) => a - b);
}
/** Plays the current practice round to its end the way the fixtures do: hint for the person, tick for computers. */
function finishRound(start: ReturnType<typeof call>) {
  let output = start;
  for (let step = 0; step < 600 && !['roundOver', 'matchOver'].includes(output.state.stage); step++) {
    const state = output.state;
    if (output.needsBot) {
      output = call({ op: 'tick', state });
      continue;
    }
    const hint = call({ op: 'hint', state, cursor: 0 });
    const type = state.stage === 'tribute' ? 'return' : hint.ids ? 'play' : 'pass';
    output = call({ op: 'action', state, action: { type, ids: hint.ids, patternId: hint.patternId,
      expectedVersion: state.version, roundId: state.game.roundId, actionId: 'record-test-' + step } });
    assert.equal(output.error, undefined);
  }
  assert.ok(['roundOver', 'matchOver'].includes(output.state.stage));
  return output;
}

test('history keeps every action in order, passes included, and numbers tricks from each lead', () => {
  const game = newGame(7, seeded(11), 1, 'history');
  while (!game.result && game.ply < 2000) {
    const seat = game.turn, leading = game.last === null, before = game.history.length;
    const choice = decide({ seat, hand: game.hands[seat], level: game.level, lead: game.last,
      counts: game.hands.map(h => h.length), finished: game.finish, returning: false });
    move(game, seat, choice.ids, choice.patternId, seat !== 0);
    const turn = game.history[before];
    assert.equal(game.history.length, before + 1);
    assert.equal(turn.seat, seat);
    assert.equal(turn.auto, seat !== 0 ? true : undefined);
    assert.equal(turn.pattern === null, choice.ids === null);
    assert.equal(turn.cards.length, choice.ids ? choice.ids.length : 0);
    const previousTrick = before > 0 ? game.history[before - 1].trick : 0;
    assert.equal(turn.trick, leading ? previousTrick + 1 : previousTrick);
  }
  assert.ok(game.result);
  assert.equal(game.history.length, game.ply);
  assert.deepEqual(idsOf(game.history.flatMap(turn => turn.cards)), idsOf(game.played));
  assert.ok(game.history.some(turn => turn.pattern === null));
});

test('a finished practice round is recorded with its deal and replays to the same ending', () => {
  const first = call({ op: 'new', testSeed: 1729, name: '不该出现在记录里的名字', difficulty: 'advanced' });
  const dealt = first.state.game.hands.map(idsOf);
  const ended = finishRound(first);
  const record: RoundRecord = call({ op: 'record', state: ended.state }).record;
  assert.equal(record.complete, true);
  assert.equal(record.round, 1);
  assert.equal(record.difficulty, 'advanced');
  assert.deepEqual(record.levels, [2, 2]);
  assert.deepEqual(record.deal!.map(idsOf), dealt);
  assert.deepEqual(record.result, ended.state.game.result);
  assert.equal(JSON.stringify(record).includes('不该出现在记录里的名字'), false);
  assert.deepEqual(ended.view.history, record.turns);
  const lines = replay(parseRounds(JSON.stringify(record) + '\n')[0], true);
  assert.ok(lines.some(line => line.startsWith('结果：')));
});

test('a tribute round records the hands as dealt before any card was exchanged', () => {
  const seed = 1729;
  let output = finishRound(call({ op: 'new', testSeed: seed }));
  for (let round = 2; round <= 4; round++) {
    const state = output.state;
    const next = call({ op: 'action', state, action: { type: 'next', expectedVersion: state.version, actionId: 'next-' + round } });
    const level = next.state.game.level;
    // Same draw order as startRound: first seat, round id, then the shuffle.
    const random = seeded(seed + round);
    const firstSeat = Math.floor(random() * 4);
    random();
    const expected = newGame(level, random, firstSeat, 'expected').hands.map(idsOf);
    output = finishRound(next);
    const record: RoundRecord = call({ op: 'record', state: output.state }).record;
    assert.deepEqual(record.deal!.map(idsOf), expected);
    replay(record);
    if (record.tribute.length > 0) {
      assert.ok(record.tribute.every(entry => entry.returned !== null));
      return;
    }
  }
  assert.fail('no round with tribute within three rounds; pick another seed');
});

test('a save from before history existed keeps playing and yields a partial record', () => {
  let output = call({ op: 'new', testSeed: 17 });
  for (let step = 0; step < 6; step++) {
    if (!output.needsBot) break;
    output = call({ op: 'tick', state: output.state });
  }
  const old = structuredClone(output.state);
  delete old.game.history;
  const viewed = call({ op: 'view', state: old });
  assert.equal(viewed.error, undefined);
  assert.deepEqual(viewed.view.history, []);
  const record: RoundRecord = call({ op: 'record', state: old }).record;
  assert.equal(record.complete, old.game.played.length === 0);
  if (!record.complete) {
    assert.equal(record.deal, null);
    assert.throws(() => replay(record), /无法重放/);
  }
});

test('replay refuses a record whose actions do not lead to its recorded ending', () => {
  const ended = finishRound(call({ op: 'new', testSeed: 5 }));
  const record: RoundRecord = call({ op: 'record', state: ended.state }).record;
  const broken = structuredClone(record);
  broken.turns.pop();
  assert.throws(() => replay(broken), /不一致/);
});
