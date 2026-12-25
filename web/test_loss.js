// Test de l'alarme de perte de données ou de position (LossAlarm de n2kdran.js), en temps simulé.
// Mêmes scénarios que LossAlarmTest.kt. Lancé par ctest, ou : node web/test_loss.js
'use strict';
const fs = require('fs'), path = require('path');
const src = fs.readFileSync(path.join(__dirname, 'n2kdran.js'), 'utf8');
const from = src.indexOf('const HOLE_MS'), to = src.indexOf('const Engine = {');
const LossAlarm = new Function(src.slice(from, to) + '\nreturn LossAlarm;')();

let a, now, fails = 0;
const reset = () => { a = new LossAlarm(); now = 1000; };
function run(s, flow, pos, muted = false) {
  const seen = [], end = now + s * 1000;
  while (now < end) {
    now += 200;
    if (flow) a.line(now);
    const k = a.update(now, pos, muted) || '-';
    if (seen[seen.length - 1] !== k) seen.push(k);
  }
  return seen.join(' ');
}
function check(name, got, want) {
  if (got !== want) { fails++; console.log(`ÉCHEC ${name} : « ${got} », attendu « ${want} »`); }
}

reset();
check('normal', run(60, true, true), '-');
check('29 s', run(29, true, false), '-');
check('30 s', run(3, true, false), '- position');
check('retour', run(15, true, true), 'position -');
check('réarmée', run(35, true, false), '- position');
check('appui', a.tap(), true);
check('second appui', a.tap(), false);
check('acquittée', run(600, true, false), '-');
check('retour', run(15, true, true), '-');
check('nouvelle perte', run(35, true, false), '- position');
reset();
run(60, true, true);
check('flux perdu', run(60, false, false), '- flow');
check('flux revenu, position pas encore', run(1, true, false), 'flow');
check('tout revenu', run(60, true, true), 'flow -');
run(60, false, false); a.tap();
check('flux revenu sans position', run(20, true, false), '- position');
reset();
check('jamais de position', run(600, true, false), '-');
reset();
run(60, true, true);
check('détresse en cours', run(60, true, false, true), '-');
check('détresse finie', run(1, true, false), 'position');
reset();
run(60, true, true);
for (let i = 0; i < 10; i++) {                 // onglet caché : un tour par minute, le flux continue
  for (let t = now + 1000; t <= now + 60000; t += 1000) a.line(t);
  now += 60000;
  check('tour espacé', a.update(now, true, false), null);
}
console.log(fails ? `${fails} échec(s)` : 'perte de données et de position : ok');
process.exit(fails ? 1 : 0);
