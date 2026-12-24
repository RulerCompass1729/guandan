import { build } from 'esbuild';
import { mkdirSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
const modulePath = resolve('.local/native-fixture-module.mjs');
await build({ entryPoints: ['src/local-game.ts'], outfile: modulePath, bundle: true, platform: 'node', format: 'esm' });
const { dispatch } = await import(pathToFileURL(modulePath));
const fixtures = [];
function record(input) {
  const output = JSON.parse(dispatch(JSON.stringify(input)));
  if (output.error) throw new Error(output.error);
  fixtures.push({ input, expected: output }); return output;
}
for (const difficulty of ['easy', 'standard', 'advanced']) for (const testSeed of [0, 17, 1729]) {
  let output = record({ op: 'new', testSeed, name: '练习牌友', difficulty });
  for (let step = 0; step < 4; step++) {
    if (output.needsBot) output = record({ op: 'tick', state: output.state });
    else {
      const suggestion = record({ op: 'hint', state: output.state, cursor: 0 });
      output = record({ op: 'action', state: output.state, action: { type: suggestion.ids ? 'play' : 'pass', ids: suggestion.ids,
        patternId: suggestion.patternId, expectedVersion: output.state.version, roundId: output.state.game.roundId, actionId: 'fixture-action-' + step } });
    }
  }
  record({ op: 'record', state: output.state });
}
// The round record must come out the same on the phone, also after tribute and for a round left unfinished.
function call(input) {
  const output = JSON.parse(dispatch(JSON.stringify(input)));
  if (output.error) throw new Error(output.error);
  return output;
}
function advance(output, step) {
  if (output.needsBot) return call({ op: 'tick', state: output.state });
  const suggestion = call({ op: 'hint', state: output.state, cursor: 0 });
  const type = output.state.stage === 'tribute' ? 'return' : suggestion.ids ? 'play' : 'pass';
  return call({ op: 'action', state: output.state, action: { type, ids: suggestion.ids, patternId: suggestion.patternId,
    expectedVersion: output.state.version, roundId: output.state.game.roundId, actionId: 'fixture-round-' + step } });
}
{
  let output = call({ op: 'new', testSeed: 1729, name: '练习牌友', difficulty: 'standard' });
  for (let round = 1; round <= 2; round++) {
    for (let step = 0; step < 600 && output.state.stage !== 'roundOver' && output.state.stage !== 'matchOver'; step++) {
      if (round === 2 && step === 12) record({ op: 'record', state: output.state });
      output = advance(output, round + '-' + step);
    }
    if (output.state.stage !== 'roundOver') throw new Error('fixture round ' + round + ' did not finish');
    const saved = record({ op: 'record', state: output.state }).record;
    if (!saved.complete || !saved.deal || !saved.result) throw new Error('fixture round ' + round + ' has no full record');
    if (round === 2 && saved.tribute.length === 0) throw new Error('fixture round 2 was expected to have tribute');
    if (round === 1) output = call({ op: 'action', state: output.state, action: { type: 'next', expectedVersion: output.state.version, actionId: 'fixture-next' } });
  }
}
const target = resolve('android/app/src/test/resources'); mkdirSync(target, { recursive: true });
writeFileSync(resolve(target, 'engine-fixtures.json'), JSON.stringify(fixtures));
console.log(JSON.stringify({ fixtures: fixtures.length, bytes: JSON.stringify(fixtures).length }));
