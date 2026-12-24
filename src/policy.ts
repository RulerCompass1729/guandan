import { type Card, point, wild } from './cards.js';
import { type Kind, type Play, legalPlays, returnable, tier } from './rules.js';

export type Difficulty = 'easy' | 'standard' | 'advanced';
export function isDifficulty(value: unknown): value is Difficulty {
  return value === 'easy' || value === 'standard' || value === 'advanced';
}
/** Missing fields in older saved games retain the original policy. */
export function difficulty(value: unknown): Difficulty { return isDifficulty(value) ? value : 'standard'; }
export interface Observation {
  seat: number; hand: Card[]; level: number; lead: { seat: number; pattern: Play['pattern'] } | null;
  counts: number[]; finished: number[]; returning: boolean;
  difficulty?: Difficulty;
  /** Cards already shown on the table. Public; only the advanced policy counts them. */
  played?: Card[];
}
export interface Decision { ids: number[] | null; patternId?: string; }

/** One planned group of the remaining hand. Runs use natural ranks; others use point(). */
interface Combo { kind: Kind; high: number; size: number; }
interface Plan { combos: Combo[]; wilds: number; }
/** Unseen cards: natural copies per rank plus unseen heart level cards. */
interface Unseen { natural: number[]; wilds: number; }
interface Context {
  level: number; unseen: Unseen | null; profile: Profile;
  /** Share of unseen cards held by opponents rather than our partner. */
  opponentShare: number;
  controlWeight: number; leadValue: number; bigPenalty: number; urgent: boolean;
}
/** Per-difficulty weights, compared by paired self-play in tools/benchmark-ai.ts. */
interface Profile {
  /** Count public played cards to judge which big cards are still unbeaten. */
  counting: boolean;
  /** An opponent at or below this many cards is a threat. */
  urgentAt: number;
  criticalAt: number;
  /** Following an opponent, play only when the result beats passing by this much. */
  passMargin: number;
  /** Extra worth of keeping big cards with long, medium and short hands. */
  flexLong: number;
  flexMid: number;
  flexShort: number;
  /** Worth of winning the lead: normally, opponent near the end, opponent about to go out. */
  leadBase: number;
  leadUrgent: number;
  leadCritical: number;
  /** Added when our own hand is two groups or fewer. */
  leadClose: number;
  /** Cost of spending a bomb (half for a joker or level card) while nobody is close to going out. */
  bigPenalty: number;
  /** Cost of leading a bomb or top card near the end while other cards remain. */
  leadSpend: number;
  leadDanger: number;
  wildValue: number;
}
const STANDARD: Profile = {
  counting: false,
  urgentAt: 5,
  criticalAt: 2,
  passMargin: 0.15,
  flexLong: 0.6,
  flexMid: 0.4,
  flexShort: 0.2,
  leadBase: 0.6,
  leadUrgent: 1,
  leadCritical: 1,
  leadClose: 0.7,
  bigPenalty: 0.5,
  leadSpend: 1,
  leadDanger: 2,
  wildValue: 0.5,
};
const ADVANCED: Profile = {
  counting: true,
  urgentAt: 7,
  criticalAt: 2,
  passMargin: 0.15,
  flexLong: 0.6,
  flexMid: 0.4,
  flexShort: 0.2,
  leadBase: 0.9,
  leadUrgent: 1,
  leadCritical: 1,
  leadClose: 0.7,
  bigPenalty: 0.5,
  leadSpend: 1,
  leadDanger: 2,
  wildValue: 0.5,
};
const EASY: Profile = {
  counting: false,
  urgentAt: 3,
  criticalAt: 1,
  passMargin: 0.15,
  flexLong: 0.6,
  flexMid: 0.4,
  flexShort: 0.2,
  leadBase: 0.3,
  leadUrgent: 1,
  leadCritical: 2,
  leadClose: 0.7,
  bigPenalty: 0.5,
  leadSpend: 0,
  leadDanger: 0,
  wildValue: 0.5,
};

const RUNS: { kind: Kind; width: number; size: number }[] = [
  { kind: 'steel', width: 2, size: 3 },
  { kind: 'pairs', width: 3, size: 2 },
  { kind: 'straight', width: 5, size: 1 },
];
const SINGLE_CONTROL: Record<number, number> = { 17: 1, 16: 0.85, 15: 0.65, 14: 0.35, 13: 0.15 };
const PAIR_CONTROL: Record<number, number> = { 17: 1, 16: 0.9, 15: 0.7, 14: 0.45, 13: 0.2 };
const TRIPLE_CONTROL: Record<number, number> = { 15: 0.7, 14: 0.5, 13: 0.3, 12: 0.15 };
/** Control at or above this counts as a big card: jokers, level cards, unbeaten tops. */
const BIG = 0.6;
const HOLD_BASE: Record<string, number> = { single: 0.1, pair: 0.15, triple: 0.3, fullhouse: 0.35, straight: 0.35, pairs: 0.4, steel: 0.45 };

function runRanks(start: number, width: number): number[] {
  const ranks: number[] = [];
  for (let i = 0; i < width; i++) {
    const rank = start + i;
    ranks.push(rank === 1 ? 14 : rank);
  }
  return ranks;
}

function takeBombs(counts: number[], level: number, combos: Combo[]): void {
  if (counts[16] === 2 && counts[17] === 2) {
    counts[16] = 0;
    counts[17] = 0;
    combos.push({ kind: 'rocket', high: 100, size: 4 });
  }
  for (let rank = 2; rank <= 14; rank++) {
    if (counts[rank] >= 4) {
      combos.push({ kind: 'bomb', high: point(rank, level), size: counts[rank] });
      counts[rank] = 0;
    }
  }
}

/** Greedy runs. With onlySingles, a straight must mostly use otherwise-unpaired ranks. */
function takeRuns(counts: number[], combos: Combo[], onlySingles: boolean): void {
  for (const run of RUNS) {
    for (let start = 1; start <= 15 - run.width; start++) {
      const ranks = runRanks(start, run.width);
      while (ranks.every(rank => counts[rank] >= run.size)) {
        if (onlySingles && run.size === 1) {
          const loose = ranks.filter(rank => counts[rank] === 1).length;
          if (loose < 3) break;
        }
        for (const rank of ranks) counts[rank] -= run.size;
        combos.push({ kind: run.kind, high: start + run.width - 1, size: run.width * run.size });
      }
    }
  }
}

function takeRest(counts: number[], level: number, combos: Combo[]): void {
  const triples: Combo[] = [];
  const pairs: Combo[] = [];
  for (let rank = 2; rank <= 17; rank++) {
    if (rank === 15) continue;
    const high = point(rank, level);
    while (rank <= 14 && counts[rank] >= 3) {
      counts[rank] -= 3;
      triples.push({ kind: 'triple', high, size: 3 });
    }
    if (counts[rank] >= 2) {
      counts[rank] -= 2;
      pairs.push({ kind: 'pair', high, size: 2 });
    }
    for (let n = 0; n < counts[rank]; n++) combos.push({ kind: 'single', high, size: 1 });
    counts[rank] = 0;
  }
  pairs.sort((a, b) => a.high - b.high);
  triples.sort((a, b) => a.high - b.high);
  // A triple carries the cheapest pair; keep A-and-above pairs as controls.
  for (const triple of triples) {
    if (pairs.length && pairs[0].high <= 13) {
      pairs.shift();
      combos.push({ kind: 'fullhouse', high: triple.high, size: 5 });
    } else combos.push(triple);
  }
  combos.push(...pairs);
}

/** Unseen copies usable as this rank; heart level cards stand in for any non-joker rank. */
function available(unseen: Unseen, rank: number): number {
  if (rank > 14) return unseen.natural[rank];
  return unseen.natural[rank] + unseen.wilds;
}

/** Plain multiplication: Math.pow may differ in the last bit between Node and Rhino. */
function power(base: number, exponent: number): number {
  let result = 1;
  for (let i = 0; i < exponent; i++) result *= base;
  return result;
}

/** Chance that opponents hold at least k of the given copies. */
function atLeast(copies: number, k: number, share: number): number {
  let below = 0;
  let choose = 1;
  for (let i = 0; i < k && i <= copies; i++) {
    below += choose * power(share, i) * power(1 - share, copies - i);
    choose = choose * (copies - i) / (i + 1);
  }
  return 1 - below;
}

/** Advanced only: chance no opponent can beat this single/pair/triple without a bomb. */
function safeChance(combo: Combo, ctx: Context): number | null {
  if (!ctx.unseen) return null;
  let need = 0;
  if (combo.kind === 'single') need = 1;
  else if (combo.kind === 'pair') need = 2;
  else if (combo.kind === 'triple' || combo.kind === 'fullhouse') need = 3;
  if (!need) return null;
  let chance = 1;
  for (let rank = 2; rank <= 17; rank++) {
    if (rank === 15 || point(rank, ctx.level) <= combo.high) continue;
    if (need === 3 && rank > 14) continue;
    let copies = available(ctx.unseen, rank);
    // A heart level card is only a level-rank single, not a single of every rank.
    if (need === 1 && rank !== ctx.level && rank <= 14) copies = ctx.unseen.natural[rank];
    chance *= 1 - atLeast(copies, need, ctx.opponentShare);
  }
  return chance;
}

/** Roughly: how often this combo wins a trick back for its owner. */
function control(combo: Combo, ctx: Context): number {
  let value = 0;
  if (combo.kind === 'rocket') return 1.4;
  if (combo.kind === 'bomb') return (combo.size >= 6 ? 1.1 : combo.size === 5 ? 1 : 0.9) + combo.high * 0.002;
  if (combo.kind === 'straightflush') return 1.05;
  if (combo.kind === 'single') value = SINGLE_CONTROL[combo.high] ?? 0;
  else if (combo.kind === 'pair') value = PAIR_CONTROL[combo.high] ?? 0;
  else if (combo.kind === 'triple' || combo.kind === 'fullhouse') value = TRIPLE_CONTROL[combo.high] ?? 0;
  else if (combo.high >= 14) value = 0.6;
  else if (combo.high === 13) value = 0.4;
  else if (combo.high >= 11) value = 0.2;
  const safe = safeChance(combo, ctx);
  if (safe !== null) value = (value + safe) / 2;
  return value;
}

/** Several bounded decompositions; the best scoring one stands for the hand. */
function plan(hand: Card[], ctx: Context): Plan {
  const original = Array(18).fill(0) as number[];
  let wilds = 0;
  for (const card of hand) {
    if (wild(card, ctx.level)) wilds++;
    else original[card.rank]++;
  }
  let best: Plan | null = null;
  let bestValue = -Infinity;
  for (let variant = 0; variant < 4; variant++) {
    const counts = original.slice();
    const combos: Combo[] = [];
    if (variant === 1) {
      takeRuns(counts, combos, false);
      takeBombs(counts, ctx.level, combos);
    } else {
      takeBombs(counts, ctx.level, combos);
      if (variant === 0) takeRuns(counts, combos, false);
      if (variant === 3) takeRuns(counts, combos, true);
    }
    takeRest(counts, ctx.level, combos);
    const candidate = { combos, wilds };
    const value = handValue(candidate, ctx);
    if (value > bestValue) {
      best = candidate;
      bestValue = value;
    }
  }
  return best!;
}

function handValue(p: Plan, ctx: Context): number {
  let value = -p.combos.length + p.wilds * ctx.profile.wildValue * ctx.controlWeight;
  for (const combo of p.combos) {
    value += control(combo, ctx) * ctx.controlWeight;
    if (combo.kind === 'single' && combo.high <= 10) value -= 0.1;
  }
  return value;
}

function unseenCards(obs: Observation): Unseen | null {
  if (!obs.played) return null;
  const natural = Array(18).fill(0) as number[];
  for (let rank = 2; rank <= 14; rank++) natural[rank] = 8;
  natural[obs.level] = 6;
  natural[16] = 2;
  natural[17] = 2;
  let wilds = 2;
  for (const card of [...obs.hand, ...obs.played]) {
    if (wild(card, obs.level)) wilds--;
    else natural[card.rank]--;
  }
  return { natural, wilds };
}

function context(obs: Observation, profile: Profile): Context {
  let nearest = Infinity;
  for (let seat = 0; seat < 4; seat++) {
    if (seat % 2 !== obs.seat % 2 && obs.counts[seat] > 0) nearest = Math.min(nearest, obs.counts[seat]);
  }
  const urgent = nearest <= profile.urgentAt;
  // Big cards keep their extra value while the hand is long and no opponent is close.
  let flex = profile.flexShort;
  if (urgent) flex = 0;
  else if (obs.hand.length >= 15) flex = profile.flexLong;
  else if (obs.hand.length >= 8) flex = profile.flexMid;
  let leadValue = profile.leadBase;
  if (nearest <= profile.criticalAt) leadValue = profile.leadCritical;
  else if (urgent) leadValue = profile.leadUrgent;
  const unseen = profile.counting ? unseenCards(obs) : null;
  let opponentShare = 0;
  if (unseen) {
    let total = unseen.wilds;
    for (const n of unseen.natural) total += n;
    let theirs = 0;
    for (let seat = 0; seat < 4; seat++) if (seat % 2 !== obs.seat % 2) theirs += obs.counts[seat];
    if (total > 0) opponentShare = Math.min(1, theirs / total);
  }
  return {
    level: obs.level,
    unseen,
    profile,
    opponentShare,
    controlWeight: 1 + flex,
    leadValue,
    bigPenalty: urgent ? 0 : profile.bigPenalty,
    urgent,
  };
}

function holdChance(play: Play, ctx: Context): number {
  if (play.pattern.kind === 'rocket') return 1;
  if (tier(play.pattern) > 0) return 0.85;
  const base = HOLD_BASE[play.pattern.kind] ?? 0.3;
  const combo = { kind: play.pattern.kind, high: play.pattern.high, size: play.cards.length };
  return base + (1 - base) * control(combo, ctx);
}

/** Compare each play, and passing, by the hand left behind and the chance to keep the lead. */
/** An opponent leads with one card left and nobody on our side acts after us: passing lets them go out. */
function lastStop(obs: Observation): boolean {
  if (!obs.lead) return false;
  const leader = obs.lead.seat;
  if (leader % 2 === obs.seat % 2 || obs.counts[leader] !== 1) return false;
  for (let seat = (obs.seat + 1) % 4; seat !== leader; seat = (seat + 1) % 4) {
    if (seat % 2 === obs.seat % 2 && obs.counts[seat] > 0) return false;
  }
  return true;
}

function playsLeft(p: Plan): number {
  return p.combos.length + (p.wilds && !p.combos.length ? 1 : 0);
}

function planned(obs: Observation, options: Play[], profile: Profile): Decision {
  const ctx = context(obs, profile);
  const before = plan(obs.hand, ctx);
  const baseValue = handValue(before, ctx);
  const leading = !obs.lead;
  const moves = playsLeft(before);
  const opponentCounts: number[] = [];
  for (let seat = 0; seat < 4; seat++) {
    if (seat % 2 !== obs.seat % 2 && obs.counts[seat] > 0) opponentCounts.push(obs.counts[seat]);
  }
  let best: Play | null = null;
  let bestValue = -Infinity;
  let bestKey = '';
  // Suits do not change the plan, so same-rank alternatives are scored once.
  const scored = new Set<string>();
  for (const play of options) {
    const shape: string[] = [];
    for (const card of play.cards) shape.push(wild(card, obs.level) ? 'w' : String(card.rank));
    shape.sort();
    const signature = play.pattern.id + '|' + shape.join(',');
    if (scored.has(signature)) continue;
    scored.add(signature);
    const used = new Set(play.cards.map(c => c.id));
    const rest = obs.hand.filter(c => !used.has(c.id));
    const after = plan(rest, ctx);
    let value = handValue(after, ctx) - baseValue;
    const bomb = tier(play.pattern) > 0;
    const played: Combo = { kind: play.pattern.kind, high: play.pattern.high, size: play.cards.length };
    // Bombs, jokers and level cards are kept for later unless someone is close to going out.
    if (rest.length) {
      if (bomb) value -= ctx.bigPenalty;
      else if (control(played, ctx) >= BIG) value -= ctx.bigPenalty / 2;
    }
    let leadWorth = ctx.leadValue;
    if (moves <= 2) leadWorth += profile.leadClose;
    const hold = holdChance(play, ctx);
    value += leadWorth * hold;
    if (leading) {
      // Near the end a bomb or top card is worth more as an answer than as a lead,
      // unless the rest goes out in one play right after it.
      if (ctx.urgent && playsLeft(after) >= 2 && (bomb || control(played, ctx) >= BIG)) value -= profile.leadSpend;
      const size = play.cards.length;
      // An opponent holding exactly this many cards may go out over a weak lead.
      if (opponentCounts.includes(size) && size <= 5) value -= profile.leadDanger * (1 - hold);
      // Prefer dumping more low cards at once.
      value += size * 0.05 - play.pattern.high * 0.01;
    }
    const key = play.cards.map(c => c.id).sort((a, b) => a - b).join(',') + '/' + play.pattern.id;
    if (value > bestValue || (value === bestValue && key < bestKey)) {
      best = play;
      bestValue = value;
      bestKey = key;
    }
  }
  // Following an opponent: pass unless the play leaves the hand better off.
  if (!leading && !lastStop(obs) && (best === null || bestValue < profile.passMargin)) return { ids: null };
  return { ids: best!.cards.map(c => c.id), patternId: best!.pattern.id };
}

function profileFor(obs: Observation): Profile {
  const mode = difficulty(obs.difficulty);
  if (mode === 'easy') return EASY;
  if (mode === 'advanced') return ADVANCED;
  return STANDARD;
}

/** Return the allowed card whose loss leaves the best-planned hand, rather than always the lowest. */
function chooseReturn(obs: Observation): Card {
  const ctx = context(obs, profileFor(obs));
  const options = returnable(obs.hand, obs.level);
  let best = options[0];
  let bestValue = -Infinity;
  const tried = new Set<number>();
  for (const card of options) {
    if (tried.has(card.rank)) continue;
    tried.add(card.rank);
    const rest = obs.hand.filter(c => c.id !== card.id);
    const value = handValue(plan(rest, ctx), ctx);
    if (value > bestValue) {
      best = card;
      bestValue = value;
    }
  }
  return best;
}

export function decide(obs: Observation): Decision {
  if (obs.returning) return { ids: [chooseReturn(obs).id] };
  const options = legalPlays(obs.hand, obs.level, obs.lead?.pattern ?? null);
  if (!options.length) return { ids: null };
  const finishing = options.find(p => p.cards.length === obs.hand.length);
  if (finishing) return { ids: finishing.cards.map(c => c.id), patternId: finishing.pattern.id };
  const mateLeading = obs.lead && obs.lead.seat % 2 === obs.seat % 2;
  if (mateLeading && obs.lead) {
    // Usually leave the lead with our partner. A next opponent who can finish
    // this single/pair is an exception: block using public counts and our own
    // high matching cards, without spending a bomb to overtake the partner.
    const next = [1, 2, 3].map(n => (obs.seat + n) % 4).find(seat => obs.counts[seat] > 0);
    const threatened = next !== undefined && next % 2 !== obs.seat % 2 &&
      ['single', 'pair'].includes(obs.lead.pattern.kind) && obs.counts[next] === obs.lead.pattern.count;
    if (threatened) {
      const blocks = options.filter(play => tier(play.pattern) === 0 && play.pattern.kind === obs.lead!.pattern.kind);
      blocks.sort((a, b) => b.pattern.high - a.pattern.high ||
        a.cards.filter(c => wild(c, obs.level)).length - b.cards.filter(c => wild(c, obs.level)).length ||
        options.indexOf(a) - options.indexOf(b));
      if (blocks.length) return { ids: blocks[0].cards.map(c => c.id), patternId: blocks[0].pattern.id };
    }
    return { ids: null };
  }
  return planned(obs, options, profileFor(obs));
}
