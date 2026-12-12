// ArtifactSMP Plugin-Test: zwei headless Bots (TesterA = OP/Angreifer, TesterB = Ziel).
// Effekte, Haltbarkeit und Items werden per /data direkt beim Server abgefragt.
const mineflayer = require('mineflayer');
const fs = require('fs');
const path = require('path');
const http = require('http');
const crypto = require('crypto');

const HOST = '127.0.0.1', PORT = 25599, VERSION = '1.21.4';
const SRV = process.argv[2];
const OUT = process.argv[3];
const Y = -60;                                    // Oberflaeche der Flachwelt
const results = [];
const logLines = [];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const J = (x) => JSON.stringify(x, (k, v) => (typeof v === 'bigint' ? v.toString() : v));

function L(...a) {
  const s = a.map((x) => (typeof x === 'string' ? x : J(x))).join(' ');
  logLines.push(new Date().toISOString().slice(11, 19) + ' ' + s);
  console.log(s);
}
function rec(name, ok, detail) {
  results.push({ name, ok: ok === null ? null : !!ok, detail });
  L(ok === null ? 'INFO' : ok ? 'PASS' : 'FAIL', name, detail === undefined ? '' : detail);
}
function writeOut() {
  try {
    fs.writeFileSync(path.join(OUT, 'test-ergebnisse.json'), J(results));
    fs.writeFileSync(path.join(OUT, 'bot-log.txt'), logLines.join('\n'));
    const pass = results.filter((r) => r.ok === true).length;
    const fail = results.filter((r) => r.ok === false).length;
    const lines = [`ArtifactSMP Plugin-Test: ${pass} bestanden, ${fail} fehlgeschlagen`, ''];
    for (const r of results) lines.push(`${r.ok === null ? 'INFO' : r.ok ? 'OK  ' : 'FEHL'}  ${r.name}${r.detail !== undefined ? '  ->  ' + J(r.detail) : ''}`);
    fs.writeFileSync(path.join(OUT, 'test-bericht.txt'), lines.join('\r\n'));
  } catch (e) { console.error(e); }
}
setTimeout(() => { rec('Gesamt-Zeitlimit (10 Min.) erreicht', false); writeOut(); process.exit(3); }, 10 * 60 * 1000);

function makeBot(name) {
  return new Promise((resolve, reject) => {
    const b = mineflayer.createBot({ host: HOST, port: PORT, username: name, version: VERSION, auth: 'offline' });
    b.packs = []; b.bars = []; b.chats = []; b.spawns = [];
    b._client.on('add_resource_pack', (d) => b.packs.push({ url: d.url, hash: d.hash, required: d.forced }));
    b.on('resourcePack', () => {
      try { b.acceptResourcePack(); } catch (e) { L(name, 'acceptResourcePack-Fehler', e.message); }
    });
    b.on('actionBar', (m) => b.bars.push({ t: Date.now(), s: m.toString() }));
    b.on('messagestr', (s, pos) => { if (pos === 'game_info') b.bars.push({ t: Date.now(), s }); else b.chats.push({ t: Date.now(), s }); });
    b.on('entitySpawn', (e) => b.spawns.push({ t: Date.now(), name: e.name }));
    b.on('kicked', (r) => L(name, 'GEKICKT', r));
    b.on('error', (e) => L(name, 'Fehler', e.message));
    b.once('spawn', () => resolve(b));
    setTimeout(() => reject(new Error('Beitritt fehlgeschlagen: ' + name)), 90000);
  });
}

let A, B, joinTime;
async function cmd(c, wait = 350) { A.chat(c); await sleep(wait); }

// Antwort eines /data-Befehls aus dem Chat lesen
async function query(c, re = /has the following entity data|Found no elements|No entity was found|hat die folgenden|Keine Elemente/) {
  const t0 = Date.now();
  A.chat(c);
  for (let i = 0; i < 40; i++) {
    await sleep(50);
    const m = A.chats.find((x) => x.t >= t0 && re.test(x.s));
    if (m) return m.s;
  }
  return '';
}
async function effects(who) {
  const s = await query(`/data get entity ${who} active_effects`);
  const out = {};
  const body = s.includes(':') ? s.slice(s.indexOf(':') + 1) : '';
  for (const part of body.split(/\}\s*,\s*\{/)) {
    const id = part.match(/id:\s*"minecraft:([a-z_]+)"/);
    if (!id) continue;
    const amp = part.match(/amplifier:\s*(\d+)b/);
    out[id[1]] = amp ? parseInt(amp[1], 10) : 0;
  }
  return out;
}
async function damageOfSlot(slot) {
  const s = await query(`/data get entity TesterA Inventory[{Slot:${slot}b}].components."minecraft:damage"`);
  const m = s.match(/data:\s*(\d+)/);
  return m ? parseInt(m[1], 10) : 0;
}
function bar(re, since) { return A.bars.some((x) => x.t >= since && re.test(x.s)); }
function bars(since) { return A.bars.filter((x) => x.t >= since).map((x) => x.s); }

async function healAll() {
  await cmd('/effect clear TesterB', 150);
  await cmd('/effect clear TesterA', 150);
  await cmd('/effect give TesterB minecraft:instant_health 1 20 true', 150);
  await cmd('/effect give TesterA minecraft:instant_health 1 3 true', 150);
  await cmd('/effect give TesterB minecraft:fire_resistance 9999 0 true', 150);
  await cmd('/effect give TesterA minecraft:fire_resistance 9999 0 true', 150);
  await cmd('/extinguish', 0);
}
// A bei x=0, B bei x=dist, beide Blick zueinander
async function arena(dist = 5, aY = Y) {
  await cmd(`/tp TesterB ${dist}.5 ${Y} 0.5 90 0`, 200);
  await cmd(`/tp TesterA 0.5 ${aY} 0.5 -90 0`, 200);
  await healAll();
  await sleep(500);
  await lookB();
}
function bEnt() { return A.players.TesterB && A.players.TesterB.entity; }
async function lookB() { const e = bEnt(); if (e) await A.lookAt(e.position.offset(0, 1.5, 0), true); await sleep(150); }
async function use() { A.activateItem(); await sleep(120); A.deactivateItem(); }
function swap() { A._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 }); }
async function sneak(fn) { A.setControlState('sneak', true); await sleep(250); await fn(); await sleep(200); A.setControlState('sneak', false); await sleep(150); }
async function hit() { const e = bEnt(); if (e) { await A.lookAt(e.position.offset(0, 1.5, 0), true); A.attack(e); } }

async function giveWeapon(id) {
  await cmd('/item replace entity TesterA hotbar.0 with minecraft:air', 200);
  await cmd('/clear TesterA minecraft:shield', 200);
  await cmd(`/artifact waffe give ${id} TesterA`, 500);
  A.setQuickBarSlot(0);
  await sleep(400);
  const nbt = await query('/data get entity TesterA SelectedItem');
  const held = A.heldItem;
  const cfg = fs.readFileSync(path.join(SRV, 'plugins', 'ArtifactSMP-plugin', id + '.yml'), 'utf8');
  const model = (cfg.match(/model:\s*(\S+)/) || [])[1];
  const abilityNames = [...cfg.matchAll(/^\s{4}name:\s*\n\s+en:\s*"[^"]*"\s*\n\s+de:\s*"([^"]+)"/gm)].map((m) => m[1].toUpperCase());
  const missing = abilityNames.filter((n) => !nbt.toUpperCase().includes(n));
  rec(`${id}: Item mit Modell, Tooltip und Unzerstörbarkeit`,
    !!held && nbt.includes(model) && nbt.includes('unbreakable') && missing.length === 0 && /lore/.test(nbt),
    { item: held && held.name, modell: model, fehlende_faehigkeiten_im_tooltip: missing });
  results.push({ name: `${id}: Item-Daten (roh)`, ok: null, detail: nbt.slice(0, 6000) });
  return nbt;
}
async function waitFor(pred, ms) { const t0 = Date.now(); while (Date.now() - t0 < ms) { if (pred()) return true; await sleep(25); } return false; }

// ---------------------------------------------------------------- Tests
async function testSetup() {
  const dir = path.join(SRV, 'plugins', 'ArtifactSMP-plugin');
  const want = ['config.yml', 'bergspalter.yml', 'blutmond_katana.yml', 'chronos_zepter.yml', 'frost_scythe.yml', 'donnerhammer.yml', 'shadow_blade.yml', 'resourcepack.zip'];
  const have = fs.existsSync(dir) ? fs.readdirSync(dir) : [];
  rec('Plugin-Ordner ArtifactSMP-plugin mit allen Config-Dateien', want.every((f) => have.includes(f)), { fehlt: want.filter((f) => !have.includes(f)) });
  const scythe = fs.readFileSync(path.join(dir, 'frost_scythe.yml'), 'utf8');
  rec('Frost-Scythe ohne Frostherz', !/frostherz/i.test(scythe));

  await waitFor(() => A.packs.length > 0, 8000);
  const p = A.packs[0];
  if (!p) { rec('Resourcepack wird beim Beitritt geschickt', false, 'kein Resourcepack-Angebot erhalten'); return; }
  rec('Resourcepack wird beim Beitritt geschickt', true, p);
  const data = await new Promise((res) => {
    http.get(p.url, (r) => { const ch = []; r.on('data', (c) => ch.push(c)); r.on('end', () => res(Buffer.concat(ch))); }).on('error', () => res(null));
  });
  const sha = data ? crypto.createHash('sha1').update(data).digest('hex') : null;
  const local = fs.readFileSync(path.join(dir, 'resourcepack.zip'));
  rec('Resourcepack-Download (Groesse + SHA-1 stimmen)', !!data && sha === p.hash && data.length === local.length, { bytes: data && data.length, sha1_ok: sha === p.hash });
  const before = A.chats.length;
  await cmd('/artifact waffe list', 800);
  const t0 = Date.now();
  await cmd('/artifact load', 1500);
  const out = A.chats.filter((c) => c.t >= t0).map((c) => c.s);
  rec('/artifact load laedt Configs, Waffen und Resourcepack neu', out.some((x) => /neu geladen/.test(x)) && out.some((x) => /Resourcepack: ready/.test(x)), out);
  rec('/artifact waffe list zeigt 6 Waffen', A.chats.slice(before).filter((c) => / - [a-z_]+ /.test(c.s)).length >= 6, A.chats.slice(before).map((c) => c.s));
}

async function testBergspalter() {
  await arena();
  await giveWeapon('bergspalter');
  await sleep(1300);
  let ef = await effects('TesterA');
  rec('Bergspalter: Resistenz I solange im Inventar', ef.resistance === 0, ef);

  await cmd('/item replace entity TesterA weapon.offhand with minecraft:shield', 1500);
  const off = A.inventory.slots[45];
  rec('Bergspalter: Schild wird aus der Zweithand genommen', (!off || off.name !== 'shield') && A.inventory.items().some((i) => i.name === 'shield'), { zweithand: off && off.name });

  await use(); await sleep(500);
  ef = await effects('TesterA');
  rec('Bergspalter: Damage Immunity (Resistenz X + Langsamkeit X)', ef.resistance === 9 && ef.slowness === 9, ef);
  const t1 = Date.now(); await use(); await sleep(500);
  rec('Bergspalter: Abklingzeit-Meldung', bar(/noch \d+ s/, t1), bars(t1));

  await arena(4);
  const y0 = B.entity.position.y, x0 = B.entity.position.x, hpY = B.health; let maxY = y0;
  const iv = setInterval(() => { maxY = Math.max(maxY, B.entity.position.y); }, 40);
  swap(); await sleep(3200); clearInterval(iv);
  const weg = B.entity.position.x - x0;
  rec('Bergspalter: Yeet (~10 hoch, 8 nach hinten, 2 Herzen)', maxY - y0 >= 7 && maxY - y0 <= 13 && weg >= 6.5 && weg <= 9.5 && hpY - B.health >= 3.5,
    { hoehe: +(maxY - y0).toFixed(2), nach_hinten: +weg.toFixed(2), schaden_inkl_fall: +(hpY - B.health).toFixed(1) });

  await arena(5);
  await cmd('/effect clear TesterA', 150);
  await cmd(`/tp TesterA 3.5 ${Y + 14} 0.5 -90 90`, 300);
  const hpA = A.health, hpB = B.health;
  A.setControlState('sneak', true);
  const fired = await waitFor(() => A.entity.position.y < Y + 3.2 && A.entity.velocity.y < 0, 4000);
  if (fired) { A.activateItem(); await sleep(80); A.deactivateItem(); }
  await sleep(1500); A.setControlState('sneak', false);
  ef = await effects('TesterB');
  rec('Bergspalter: Stun-Slam (Schaden + Betaeubung, kein Fallschaden)', fired && hpB - B.health >= 5 && ef.slowness === 6 && A.health >= hpA - 0.01,
    { ausgeloest: fired, schaden_b: +(hpB - B.health).toFixed(1), b_effekte: ef, leben_a_vorher: hpA, leben_a_nachher: A.health });
  await cmd('/item replace entity TesterA hotbar.0 with minecraft:air', 200);
  await cmd('/effect clear TesterA', 150);
  await sleep(1500);
  ef = await effects('TesterA');
  rec('Bergspalter: Resistenz endet, wenn der Bergspalter weg ist', ef.resistance === undefined, ef);
}

async function testKatana() {
  await arena(5);
  await giveWeapon('blutmond_katana');
  await lookB();
  const x0 = A.entity.position.x, hp = B.health;
  await use(); await sleep(900);
  rec('Katana: Iaido-Schnitt (Dash ~8 Bloecke + 3 Herzen)', A.entity.position.x - x0 >= 5.5 && hp - B.health >= 5, { dash: +(A.entity.position.x - x0).toFixed(2), schaden: +(hp - B.health).toFixed(1) });

  swap(); await sleep(500);
  let ef = await effects('TesterA');
  rec('Katana: Blutmond-Rausch (Schnelligkeit II + Eile III)', ef.speed === 1 && ef.haste === 2, ef);

  await arena(2);
  await sneak(use);
  const hpA = A.health;
  const a = B.players.TesterA && B.players.TesterA.entity;
  if (a) { await B.lookAt(a.position.offset(0, 1.5, 0), true); B.attack(a); }
  await sleep(600);
  ef = await effects('TesterB');
  rec('Katana: Parade (Schaden geblockt, Angreifer betaeubt)', A.health >= hpA - 0.01 && ef.slowness === 6, { leben_a: [hpA, A.health], b_effekte: ef });

  // Bleeding: 3 Treffer in Folge -> +1 Schaden (Stufe I)
  await sleep(5200);                                   // Parade + Betaeubung abwarten
  await arena(2); await sleep(400);
  const tc = Date.now();
  for (let k = 0; k < 3; k++) { await hit(); await sleep(650); }
  rec('Katana: Bleeding-Combo (3 Treffer = +1 Schaden)', bar(/Combo x3\s+\+1/, tc), bars(tc));
}

async function testScythe() {
  await arena(5.5);
  await giveWeapon('frost_scythe');
  const hpN = B.health;
  await use(); await sleep(500);
  let ef = await effects('TesterB');
  rec('Frost-Scythe: Frost-Nova (Eisexplosion 1 Herz + Langsamkeit V, Radius 6)', ef.slowness === 4 && hpN - B.health >= 1.5, { b_effekte: ef, schaden: +(hpN - B.health).toFixed(1) });

  await arena(5);
  const t0 = Date.now(), hp = B.health;
  await sneak(use);
  await sleep(1800);
  rec('Frost-Scythe: Scythe-Throw (Sense fliegt + 3 Herzen)', A.spawns.some((s) => s.t >= t0 && s.name === 'item_display') && hp - B.health >= 5,
    { sense_gesehen: A.spawns.some((s) => s.t >= t0 && s.name === 'item_display'), schaden: +(hp - B.health).toFixed(1) });

  await arena(2); await sleep(400);
  const t1 = Date.now();
  for (let i = 0; i < 5; i++) { await hit(); await sleep(560); }
  await sleep(500);
  rec('Frost-Scythe: Cyclone-Spin nach 5 Treffern', bar(/Cyclone-Spin/, t1), bars(t1));
}

async function testHammer() {
  await arena(10);
  await giveWeapon('donnerhammer');
  const nbt = results.find((r) => r.name === 'donnerhammer: Item-Daten (roh)');
  rec('Donnerhammer: Basis Streitkolben mit Dichte IV + Pluenderung III', A.heldItem && A.heldItem.name === 'mace' && /density.{0,4}4/.test(nbt.detail) && /looting.{0,4}3/.test(nbt.detail), { item: A.heldItem && A.heldItem.name });
  const ARMOR = ['head:netherite_helmet', 'chest:netherite_chestplate', 'legs:netherite_leggings', 'feet:netherite_boots'];
  for (const a of ARMOR) { const [slot, item] = a.split(':'); await cmd(`/item replace entity TesterB armor.${slot} with minecraft:${item}[enchantments={protection:4}]`, 150); }
  await lookB();
  const t0 = Date.now(), hp = B.health;
  await use(); await sleep(800);
  let ef = await effects('TesterB');
  for (const a of ARMOR) await cmd(`/item replace entity TesterB armor.${a.split(':')[0]} with minecraft:air`, 120);
  rec('Donnerhammer: Blitzschlag durch volle Netherite-Ruestung mit Schutz IV (4 Herzen kommen voll an)', A.spawns.some((s) => s.t >= t0 && s.name === 'lightning_bolt') && hp - B.health >= 7 && ef.slowness === 6,
    { blitz: A.spawns.some((s) => s.t >= t0 && s.name === 'lightning_bolt'), schaden: +(hp - B.health).toFixed(1), b_effekte: ef });

  const t1 = Date.now();
  await sneak(use); await sleep(300);
  rec('Donnerhammer: Statische Ladung aktiviert', bar(/Statische Ladung/, t1), bars(t1));

  await arena(3);
  await cmd(`/tp TesterA 2.5 ${Y + 4} 0.5 -90 90`, 250);
  const t2 = Date.now(), hp2 = B.health;
  const falling = await waitFor(() => A.entity.position.y < Y + 2.2 && A.entity.velocity.y < 0, 3000);
  if (falling) await hit();
  await sleep(900);
  rec('Donnerhammer: Smash-Treffer im Fallen ruft Blitz', falling && A.spawns.some((s) => s.t >= t2 && s.name === 'lightning_bolt'),
    { im_fall_getroffen: falling, blitz: A.spawns.some((s) => s.t >= t2 && s.name === 'lightning_bolt'), schaden: +(hp2 - B.health).toFixed(1) });

  await arena(5);
  await cmd(`/tp TesterA 3.5 ${Y + 11} 0.5 -90 0`, 250);
  const t3 = Date.now();
  await waitFor(() => A.entity.onGround && A.entity.position.y < Y + 0.5, 4000);
  await sleep(600);
  ef = await effects('TesterB');
  rec('Donnerhammer: Schockwelle nach Sturz > 8 Bloecke', ef.slowness === 1 && bar(/Schockwelle/, t3), { b_effekte: ef, meldungen: bars(t3) });
}

async function testShadow() {
  await arena(6);
  await giveWeapon('shadow_blade');
  await lookB();
  const t0 = Date.now();
  await use(); await sleep(1000);
  let ef = await effects('TesterB');
  rec('Shadow-Blade: Dagger Slash (X-Projektil, Blindheit 15 s)', ef.blindness === 0 && bar(/Dagger Slash/, t0), { b_effekte: ef });

  await arena(10);
  await lookB();
  swap(); await sleep(700);
  const d = bEnt() ? A.entity.position.distanceTo(bEnt().position) : 99;
  rec('Shadow-Blade: Schattenschritt (hinter den Gegner)', d < 2.6, { abstand: +d.toFixed(2) });

  await arena(8);
  const hpA = A.health, y0 = A.entity.position.y; let maxY = y0;
  const iv = setInterval(() => { maxY = Math.max(maxY, A.entity.position.y); }, 40);
  await sneak(use);
  await sleep(2500); clearInterval(iv);
  rec('Shadow-Blade: Shadow Leap (Sprung ohne Fallschaden)', maxY - y0 >= 1.0 && A.health >= hpA - 0.01, { hoehe: +(maxY - y0).toFixed(2), leben_a: [hpA, A.health] });

  // Backstep (passiv): Treffer von vorn vs. Treffer in den Ruecken (B schaut Richtung -X)
  await arena(2); await sleep(1000);
  let hp = B.health; await hit(); await sleep(250);
  const normal = hp - B.health;
  await cmd(`/tp TesterA 3.7 ${Y} 0.5 90 0`, 300);
  await cmd(`/tp TesterB 2.5 ${Y} 0.5 90 0`, 300);
  await sleep(900);
  hp = B.health; await hit(); await sleep(250);
  const boosted = hp - B.health;
  rec('Shadow-Blade: Backstab passiv (Treffer in den Ruecken 2x)', normal > 0 && boosted / normal >= 1.7 && boosted / normal <= 2.3, { von_vorn: +normal.toFixed(2), von_hinten: +boosted.toFixed(2) });
  rec('Shadow-Blade: Grundschaden ~6 + Schaerfe IV', normal >= 7 && normal <= 9.5, { schaden_normaler_treffer: +normal.toFixed(2), erwartet: '6 + 2.5 = 8.5' });
}

async function testCrossbow() {
  await arena(8);
  await giveWeapon('dragons_crossbow');
  await cmd('/effect give TesterB minecraft:fire_resistance 60 0 true', 200);
  await lookB();
  let hp = B.health; const t0 = Date.now();
  await use(); await sleep(1200);
  const arrowDmg = hp - B.health;
  rec('Drachen-Armbrust: Feuerpfeil (2 Herzen durch Ruestung + Brennen trotz Feuerresistenz)', arrowDmg >= 3.9 && bar(/Fire Arrow|Feuerpfeil/, t0), { schaden_nach_1_2s: +arrowDmg.toFixed(2) });
  await sleep(3000);
  const total = hp - B.health;
  rec('Drachen-Armbrust: Hoellenfeuer (3 s Brennen, ignoriert Feuerresistenz)', total >= arrowDmg + 1.5, { schaden_gesamt: +total.toFixed(2), erwartet: '4 + 3' });

  await arena(10); await healAll(); await sleep(500);
  hp = B.health;
  swap(); await sleep(2500);
  const meteorDmg = hp - B.health;
  rec('Drachen-Armbrust: Meteor (4 Herzen im Umkreis)', meteorDmg >= 7.5, { schaden: +meteorDmg.toFixed(2) });
  await cmd('/effect clear TesterB', 200);
}

async function testTrident() {
  await arena(6);
  await giveWeapon('poseidons_trident');
  await lookB();
  let hp = B.health; const t0 = Date.now();
  await use(); await sleep(1500);
  const waveDmg = hp - B.health;
  let ef = await effects('TesterB');
  rec('Poseidons Dreizack: Flutwelle (3 Herzen + Slowness)', waveDmg >= 5.5 && ef.slowness !== undefined && bar(/Tidal Wave|Flutwelle/, t0), { schaden: +waveDmg.toFixed(2), b_effekte: ef });

  await arena(8); await cmd('/effect clear TesterB', 200);
  hp = B.health;
  const p0 = A.entity.position.clone();
  swap(); await sleep(1200);
  const moved = A.entity.position.distanceTo(p0);
  rec('Poseidons Dreizack: Sturmflut (Riptide an Land)', moved >= 4 && hp - B.health >= 5.5, { strecke: +moved.toFixed(2), schaden: +(hp - B.health).toFixed(2) });

  await arena(2); await cmd('/effect clear TesterB', 200); await sleep(800);
  await hit(); await sleep(300);
  ef = await effects('TesterB');
  rec('Poseidons Dreizack: Gezeitengriff (Treffer verlangsamt)', ef.slowness !== undefined, { b_effekte: ef });
  await cmd('/effect clear TesterB', 200);
}

async function testTrust() {
  await cmd('/trust TesterB', 500);
  B.chat('/trust accept TesterA'); await sleep(800);
  await giveWeapon('frost_scythe');
  await cmd('/artifact waffe resetcd TesterA', 200);
  await arena(4);
  let hp = B.health;
  await use(); await sleep(600);
  let ef = await effects('TesterB');
  rec('Trust: Frost-Nova trifft getrusteten Spieler nicht', ef.slowness === undefined && hp - B.health < 0.5, { b_effekte: ef, schaden: +(hp - B.health).toFixed(1) });
  await cmd('/untrust TesterB', 500);
  await cmd('/artifact waffe resetcd TesterA', 200);
  await arena(4);
  hp = B.health;
  await use(); await sleep(600);
  ef = await effects('TesterB');
  rec('Trust: nach /untrust trifft Frost-Nova wieder', ef.slowness === 4, { b_effekte: ef });
  await cmd('/artifact waffe resetcd TesterA', 200);
}

async function testCombat() {
  await arena(2);
  await cmd('/item replace entity TesterA hotbar.1 with minecraft:ender_pearl 4', 200);
  await cmd('/item replace entity TesterB hotbar.0 with minecraft:diamond 5', 200);
  await cmd('/item replace entity TesterA hotbar.2 with minecraft:tnt_minecart 2', 300);
  await hit(); await sleep(700);                       // A trifft B -> beide im Kampf
  const tntSlot = A.inventory.slots[38];
  rec('Im Kampf: TNT-Loren fallen beim Kampfbeginn aus der Hotbar', !tntSlot || tntSlot.name !== 'tnt_minecart', { hotbar_slot_3: tntSlot && tntSlot.name });
  A.setQuickBarSlot(1); await sleep(300);
  const t0 = Date.now(); await use(); await sleep(700);
  rec('Im Kampf: Enderperle blockiert', !A.spawns.some((x) => x.t >= t0 && x.name === 'ender_pearl') && bar(/Enderperlen|ender pearls/i, t0), bars(t0));
  A.setQuickBarSlot(0);
  B.quit(); await sleep(1500);                         // B loggt sich im Kampf aus
  const drops = Object.values(A.entities).filter((e) => e.name === 'item').length;
  B = await makeBot('TesterB'); await sleep(3000);
  const inv = B.inventory.items().length;
  rec('Im Kampf: Ausloggen -> Items gedroppt, Inventar beim Wiederkommen leer', drops >= 1 && inv === 0, { items_am_boden: drops, inventar_b: inv });
  await cmd('/kill @e[type=item]', 300);
}

async function testZepter() {
  // Rewind braucht einen Haltbarkeits-Stand von vor dem Schaden (Speicherung alle 60 s)
  const wait = joinTime + 70000 - Date.now();
  if (wait > 0) { L(`warte ${Math.ceil(wait / 1000)} s auf den Rewind-Speicherstand`); await sleep(wait); }
  await arena(2);
  A.setQuickBarSlot(8); await sleep(400);
  for (let i = 0; i < 3; i++) { await hit(); await sleep(700); }
  const dmgBefore = await damageOfSlot(8);

  await giveWeapon('chronos_zepter');
  await cmd('/gamerule doDaylightCycle false', 200);
  await arena(4);
  await use(); await sleep(600);
  const att = await query('/attribute TesterB minecraft:movement_speed get', /movement|Movement|Bewegung/);
  const speed = parseFloat((att.match(/(\d+\.\d+)/) || [])[1]);
  rec('Chronos-Zepter: Zeitstopp-Zone (Gegner 60 % langsamer)', speed > 0 && speed < 0.06, { bewegungstempo_b: speed, normal: 0.1, meldung: att });

  // Zeitsprung: zurueck an die Stelle von vor 10 Sekunden
  await cmd(`/tp TesterA 20.5 ${Y} 20.5`, 300);
  await sleep(10500);
  await cmd(`/tp TesterA 0.5 ${Y} 0.5`, 300);
  await sleep(400);
  await sneak(use); await sleep(700);
  const dWarp = Math.hypot(A.entity.position.x - 20.5, A.entity.position.z - 20.5);
  rec('Chronos-Zepter: Zeitsprung (zurueck an die Stelle von vor 10 s)', dWarp < 2.0, { abstand_zum_alten_punkt: +dWarp.toFixed(2) });

  const t2 = Date.now();
  swap(); await sleep(800);
  const dmgAfter = await damageOfSlot(8);
  rec('Chronos-Zepter: Rewind (Haltbarkeit zurueckgesetzt)', dmgBefore > 0 && dmgAfter < dmgBefore, { schaden_vorher: dmgBefore, schaden_nachher: dmgAfter, meldung: bars(t2) });
  rec('Chronos-Zepter: Deja-vu (5 % Zufall) - nicht automatisch getestet', null);
}

(async () => {
  try {
    A = await makeBot('TesterA');
    joinTime = Date.now();
    await sleep(1500);
    B = await makeBot('TesterB');
    await sleep(2500);
    await cmd('/language de');
    await cmd('/gamemode survival TesterA');
    await cmd('/gamemode survival TesterB');
    await cmd('/attribute TesterB minecraft:max_health base set 1000');
    await cmd('/gamerule doImmediateRespawn true');
    await cmd('/gamerule sendCommandFeedback true');
    await cmd('/item replace entity TesterA hotbar.8 with minecraft:iron_sword');
    for (const [name, fn] of [['Grundfunktionen', testSetup], ['Bergspalter', testBergspalter], ['Blutmond-Katana', testKatana],
      ['Frost-Scythe', testScythe], ['Donnerhammer', testHammer], ['Shadow-Blade', testShadow], ['Drachen-Armbrust', testCrossbow], ['Poseidons Dreizack', testTrident], ['Trust', testTrust], ['Im Kampf', testCombat], ['Chronos-Zepter', testZepter]]) {
      L('---', name, '---');
      try { await fn(); } catch (e) { rec(`${name}: Test abgebrochen`, false, e.stack); }
      writeOut();
    }
    results.push({ name: 'Alle Aktionsleisten-Meldungen von TesterA', ok: null, detail: A.bars.map((b) => b.s) });
  } catch (e) {
    rec('Testlauf', false, e.stack);
  }
  writeOut();
  try { A.chat('/stop'); } catch (e) {}
  await sleep(1500);
  process.exit(0);
})();
