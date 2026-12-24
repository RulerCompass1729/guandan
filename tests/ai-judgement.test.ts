import test from 'node:test';
import assert from 'node:assert/strict';
import { type Card, type Suit, deck } from '../src/cards.js';
import { classify, tier } from '../src/rules.js';
import { decide, type Difficulty } from '../src/policy.js';

const all = deck();
const MODES: Difficulty[] = ['easy', 'standard', 'advanced'];

function card(rank: number, suit: Suit = 'S', copy = 0): Card {
  const wanted: Suit = rank >= 16 ? 'J' : suit;
  const matches = all.filter(x => x.rank === rank && x.suit === wanted);
  return matches[copy];
}

function single(rank: number, suit: Suit = 'C') {
  const found = classify([card(rank, suit)], 7).find(p => p.kind === 'single');
  assert.ok(found);
  return found;
}

for (const mode of MODES) {
  test(mode + ': early on, passes a small single rather than spend the joker or bomb or split a pair', () => {
    const bigJoker = card(17);
    const bomb = [card(9, 'S'), card(9, 'H'), card(9, 'C'), card(9, 'D')];
    const pairs = [card(3), card(3, 'H'), card(5), card(5, 'H'), card(6), card(6, 'H'), card(8), card(8, 'H'),
      card(12), card(12, 'H'), card(13), card(13, 'H')];
    const hand = [bigJoker, ...bomb, ...pairs];
    const decision = decide({ seat: 0, hand, level: 7, lead: { seat: 3, pattern: single(4) },
      counts: [hand.length, 26, 27, 26], finished: [], returning: false, difficulty: mode, played: [card(4, 'C')] });
    assert.equal(decision.ids, null, '不要: every way to beat it costs a joker, a bomb or a pair');
  });

  test(mode + ': early on, a leftover single answers a small single instead of the big joker', () => {
    const bigJoker = card(17);
    const hand = [bigJoker, card(3), card(3, 'H'), card(5), card(5, 'H'), card(8), card(8, 'H'),
      card(11), card(12), card(12, 'H'), card(13), card(13, 'H'), card(10), card(10, 'H'), card(6), card(6, 'H')];
    const decision = decide({ seat: 0, hand, level: 7, lead: { seat: 3, pattern: single(4) },
      counts: [hand.length, 26, 27, 26], finished: [], returning: false, difficulty: mode, played: [card(4, 'C')] });
    assert.deepEqual(decision.ids, [card(11).id], 'the lone jack goes, the joker stays');
  });

  test(mode + ': an opponent about to go out is stopped, with a bomb if needed', () => {
    const bomb = [card(9, 'S'), card(9, 'H'), card(9, 'C'), card(9, 'D')];
    const hand = [...bomb, card(3), card(5)];
    const decision = decide({ seat: 0, hand, level: 7, lead: { seat: 3, pattern: single(14) },
      counts: [hand.length, 10, 12, 1], finished: [], returning: false, difficulty: mode, played: [card(14, 'C')] });
    assert.ok(decision.ids, 'must not pass and let the last card go out');
    const chosen = classify(hand.filter(c => decision.ids!.includes(c.id)), 7).find(p => p.id === decision.patternId);
    assert.ok(chosen && tier(chosen) > 0, 'only the bomb can stop the ace');
  });

  test(mode + ': as the last one who can answer, stops an opponent holding one card even if it breaks a run', () => {
    const hand = [card(3, 'D'), card(3, 'D', 1), card(7, 'S'), card(7, 'H'), card(11, 'C'), card(11, 'D'),
      card(12, 'H'), card(12, 'C'), card(13, 'S'), card(13, 'S', 1)];
    const lead = classify([card(10, 'S'), card(10, 'H')], 8).find(p => p.kind === 'pair');
    assert.ok(lead);
    const decision = decide({ seat: 2, hand, level: 8, lead: { seat: 3, pattern: lead }, counts: [1, 0, hand.length, 1],
      finished: [1], returning: false, difficulty: mode, played: [card(10, 'S'), card(10, 'H')] });
    assert.ok(decision.ids, 'a pass gives seat 3 the lead and its last card goes out');
  });

  test(mode + ': near the end, leads a low single and keeps the bomb to answer with', () => {
    const bomb = [card(9, 'S'), card(9, 'H'), card(9, 'C'), card(9, 'D')];
    const hand = [...bomb, card(4), card(6, 'H')];
    const decision = decide({ seat: 0, hand, level: 7, lead: null, counts: [hand.length, 2, 10, 8],
      finished: [], returning: false, difficulty: mode, played: [] });
    assert.deepEqual(decision.ids, [card(4).id], 'seat 1 has two cards; the bomb stops them later');
  });

  test(mode + ': near the end, leads the bomb when one more play empties the hand', () => {
    const bomb = [card(9, 'S'), card(9, 'H'), card(9, 'C'), card(9, 'D')];
    const hand = [...bomb, card(4), card(4, 'H')];
    const decision = decide({ seat: 0, hand, level: 7, lead: null, counts: [hand.length, 2, 8, 10],
      finished: [], returning: false, difficulty: mode, played: [] });
    assert.deepEqual(decision.ids, bomb.map(c => c.id), 'bomb then the pair goes out; splitting it into 999+44 holds less often');
  });

  test(mode + ': the tribute return keeps a pair and gives back a lone low card', () => {
    const hand = [card(3), card(3, 'H'), card(6), card(11), card(12), card(13), card(14), card(16), card(17)];
    const decision = decide({ seat: 0, hand, level: 7, lead: null, counts: [hand.length, 27, 27, 27],
      finished: [], returning: true, difficulty: mode });
    assert.deepEqual(decision.ids, [card(6).id]);
  });
}
