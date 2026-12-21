// Waffen-Test im Spiel (ohne Strukturen): jede Faehigkeit aller 8 Waffen wird mit echten Bots ausgeloest und gegen
// die Vorgaben aus den Waffen-Dateien geprueft: Schaden pro Treffer, Ruestung + Resistenz werden durchdrungen,
// Absorptionsherzen fangen den Schaden ZUERST ab, Abklingzeit, Effekte (Betaeubung, Blindheit, Verlangsamung ...),
// Angriffsschaden/-tempo der Waffe. Aufruf ueber run.sh mit TEST_FILE=weapons.js.
const mineflayer = require('mineflayer')
const fs = require('fs')
const path = require('path')
const V3 = require('vec3')

const VERSION = process.env.MC_VERSION || '1.21.11'
const results = []
let failed = false
function ok (name, cond, info = '') {
  results.push(`${cond ? 'OK  ' : 'FAIL'} ${name}${info ? ' - ' + info : ''}`)
  console.log(results[results.length - 1])
  if (!cond) failed = true
}
const sleep = ms => new Promise(r => setTimeout(r, ms))
const con = c => { console.log('[Konsole] ' + c); fs.appendFileSync(process.env.CONSOLE, c + '\n') }
// nur vollstaendige Zeilen (sonst verschluckt slice(from) die erste neue Zeile)
const log = () => { const l = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n'); l.pop(); return l }
const SRV = path.dirname(process.env.SERVER_LOG)
// Die Server-Ausgabe kommt gepuffert in der Datei an: vor jedem Auswerten eine Markierung schreiben und warten,
// bis sie im Log steht - dann ist auch alles davor angekommen.
let syncN = 0
async function sync () {
  const id = `WAFFENTEST_SYNC_${++syncN}`
  con(`say ${id}`)
  for (let i = 0; i < 60; i++) { if (fs.readFileSync(process.env.SERVER_LOG, 'utf8').includes(id)) return; await sleep(200) }
}

function join (name) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: VERSION, auth: 'offline' })
    bot.chatLog = []
    bot.on('messagestr', m => { bot.chatLog.push(m); console.log(`[${name} chat] ${m}`) })
    bot.on('resourcePack', () => bot.acceptResourcePack())
    bot.once('spawn', () => resolve(bot))
    bot.once('kicked', r => reject(new Error(`${name} gekickt: ${JSON.stringify(r)}`)))
    bot.once('error', reject)
    setTimeout(() => reject(new Error(`${name}: Timeout beim Beitritt`)), 60000)
  })
}

// Werte aus den Waffen-Dateien auf dem Server (einfacher YAML-Leser fuer "faehigkeiten.<key>.<feld>")
function spec (weapon) {
  const txt = fs.readFileSync(path.join(SRV, 'plugins', 'ArtifactSMP-plugin', weapon + '.yml'), 'utf8')
  const out = { item: {}, ab: {} }
  let sec = null, ab = null
  for (const raw of txt.split('\n')) {
    const line = raw.replace(/\s+#.*$/, '')
    if (/^item:/.test(line)) { sec = 'item'; continue }
    if (/^faehigkeiten:/.test(line)) { sec = 'ab'; continue }
    if (/^\S/.test(line)) { sec = null; continue }
    let m
    if (sec === 'item' && (m = /^ {2}(\w+):\s*([\d.]+)\s*$/.exec(line))) out.item[m[1]] = parseFloat(m[2])
    if (sec === 'ab' && (m = /^ {2}(\w+):\s*$/.exec(line))) { ab = m[1]; out.ab[ab] = {} }
    if (sec === 'ab' && ab && (m = /^ {4}(\w+):\s*([\w.]+)\s*$/.exec(line))) out.ab[ab][m[1]] = /^[\d.]+$/.test(m[2]) ? parseFloat(m[2]) : m[2]
  }
  return out
}

async function main () {
  const a = await join('TestBot')       // Angreifer (OP)
  const b = await join('TestBot2')      // Ziel
  await sleep(4000)
  con('gamerule doMobSpawning false'); con('gamerule spawn_mobs false'); con('kill @e[type=!minecraft:player]')
  con('gamerule naturalRegeneration false'); con('gamerule natural_health_regeneration false')
  con('time set day'); con('weather clear')
  const ARENA = [300, -60, 300]

  const cmd = async (c, wait = 900) => { a.chatLog.length = 0; a.chat('/' + c); await sleep(wait); return a.chatLog.join(' ') }
  const effectsOf = async (who) => {
    const txt = await cmd(`data get entity ${who} active_effects`, 900)
    const out = {}
    for (const m of txt.matchAll(/\{([^{}]*id: "minecraft:(\w+)"[^{}]*)\}/g)) {
      const amp = /amplifier: (-?\d+)b/.exec(m[1]); const dur = /duration: (-?\d+)/.exec(m[1])
      out[m[2]] = { amp: amp ? parseInt(amp[1]) : 0, dur: dur ? parseInt(dur[1]) : 0 }
    }
    return out
  }
  const resetVictim = async (dist = 4, dx = 0) => {
    con('gamemode survival TestBot2'); con('effect clear TestBot2'); con('clear TestBot2')
    for (const [slot, it] of [['head', 'diamond_helmet'], ['chest', 'diamond_chestplate'], ['legs', 'diamond_leggings'], ['feet', 'diamond_boots']]) {
      con(`item replace entity TestBot2 armor.${slot} with ${it}[enchantments={protection:4}]`)
    }
    con('effect give TestBot2 instant_health 1 10 true')
    con('effect give TestBot2 resistance 600 1 true')            // Resistenz II: Faehigkeiten muessen durch
    con('effect give TestBot2 absorption 600 1 true')            // 4 Absorptionsherzen: muessen zuerst abfangen
    pinAt = `${ARENA[0] + 0.5 + dx} ${ARENA[1]} ${ARENA[2] + 0.5 + dist} 180 0`
    con(`tp TestBot2 ${pinAt}`)
    await sleep(1200)
  }
  const resetAttacker = async (weapon) => {
    con('gamemode survival TestBot'); con('clear TestBot'); con('effect clear TestBot'); con('effect give TestBot instant_health 1 10 true')
    con(`a waffe give ${weapon} TestBot`); con('a waffe resetcd TestBot')
    con(`tp TestBot ${ARENA[0] + 0.5} ${ARENA[1]} ${ARENA[2] + 0.5} 0 0`)
    await sleep(1500)
    a.setQuickBarSlot(0)
    const it = a.inventory.slots[36]
    if (!it) { const w = a.inventory.items()[0]; if (w) await a.equip(w, 'hand') }
    await sleep(300)
  }
  let pinAt = null
  const pin = () => { if (pinAt) con(`tp TestBot2 ${pinAt}`) }
  const victimEntity = () => a.players.TestBot2 && a.players.TestBot2.entity
  const aimVictim = async (dy = 1.2) => { const e = victimEntity(); if (e) await a.lookAt(e.position.offset(0, dy, 0), true); await sleep(150) }
  const trigger = async (kind) => {
    const sneak = kind === 'SR' || kind === 'SF'
    if (sneak) { a.setControlState('sneak', true); await sleep(300) }
    if (kind === 'R' || kind === 'SR') { a.activateItem(); await sleep(120); a.deactivateItem() }
    else a._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    await sleep(250)
    if (sneak) a.setControlState('sneak', false)
  }
  const dmgLines = (from) => log().slice(from).filter(l => l.includes('[Dmg-Debug] TestBot -> TestBot2:')).map(l => {
    const m = /Soll ([\d.]+), Leben ([\d.]+) -> ([\d.]+), Absorption ([\d.]+) -> ([\d.]+)/.exec(l)
    return m ? { soll: +m[1], hp0: +m[2], hp1: +m[3], ab0: +m[4], ab1: +m[5] } : null
  }).filter(Boolean)
  const usedLines = (from, key) => log().slice(from).filter(l => l.includes(`[Faehigkeit-Debug] TestBot nutzt ${key} (`))
  const stunLines = (from, who) => log().slice(from).filter(l => l.includes(`[Stun-Debug] ${who} betaeubt fuer`)).map(l => +/fuer (\d+) Ticks/.exec(l)[1])

  // Treffer pruefen: jeder Treffer hat genau den Soll-Schaden, Ruestung/Resistenz zaehlen nicht, Absorption zuerst
  const checkHits = (label, hits, allowed, minHits = 1) => {
    const bad = hits.filter(h => !allowed.some(x => Math.abs(h.soll - x) < 0.01))
    ok(`${label}: Schaden laut Vorgabe (${allowed.join(' / ')})`, hits.length >= minHits && bad.length === 0,
      `${hits.length} Treffer: ${hits.map(h => h.soll).join(', ') || '-'}`)
    if (!hits.length) return
    const h = hits[0]
    const taken = (h.hp0 - h.hp1) + (h.ab0 - h.ab1)
    ok(`${label}: geht durch Diamant-Ruestung Schutz IV + Resistenz II`, Math.abs(taken - h.soll) < 0.05, `Soll ${h.soll}, angekommen ${taken.toFixed(2)}`)
    const absorbFirst = h.ab0 >= h.soll ? (Math.abs(h.hp0 - h.hp1) < 0.05 && Math.abs(h.ab0 - h.ab1 - h.soll) < 0.05)
      : (h.ab1 < 0.05 && Math.abs(h.hp0 - h.hp1 - (h.soll - h.ab0)) < 0.05)
    ok(`${label}: Absorptionsherzen fangen zuerst ab`, h.ab0 > 0 && absorbFirst, `Absorption ${h.ab0} -> ${h.ab1}, Leben ${h.hp0} -> ${h.hp1}`)
  }
  const checkCooldown = async (label, key, kind, seconds, from) => {
    await sync()
    const u = usedLines(from, key)
    const m = u.length ? /Abklingzeit (\d+) s/.exec(u[0]) : null
    ok(`${label}: Abklingzeit ${seconds} s`, !!m && +m[1] === seconds, u[0] ? u[0].replace(/^.*\[Faehigkeit-Debug\] /, '') : 'nicht ausgeloest; im Log: ' + log().slice(from).filter(l => /Faehigkeit-Debug/.test(l)).map(l => l.replace(/^.*\[Faehigkeit-Debug\] /, '')).slice(0, 4).join(' | '))
    await sync()
    const n = log().length
    await trigger(kind)
    await sleep(800)
    await sync()
    ok(`${label}: in der Abklingzeit nicht nochmal nutzbar`, usedLines(n, key).length === 0, `${usedLines(n, key).length} weitere Nutzungen`)
  }
  const checkEffect = (label, effs, id, amp, ticks, tol = 30) => {
    const e = effs[id]
    ok(`${label}: ${id} ${amp + 1} fuer ${(ticks / 20).toFixed(1)} s`, !!e && e.amp === amp && e.dur <= ticks + 2 && e.dur >= ticks - tol,
      e ? `Stufe ${e.amp + 1}, noch ${e.dur} Ticks` : 'Effekt fehlt: ' + Object.keys(effs).join(', '))
  }

  // ---------------------------------------------------------------- Grundwerte aller Waffen (Angriffsschaden/-tempo)
  for (const w of ['blutmond_katana', 'dragons_crossbow', 'donnerhammer', 'shadow_blade', 'poseidons_trident', 'bergspalter', 'chronos_zepter', 'frost_scythe']) {
    const s = spec(w)
    await resetAttacker(w)
    const d = await cmd('attribute TestBot minecraft:attack_damage get')
    const sp = await cmd('attribute TestBot minecraft:attack_speed get')
    const dv = /(-?[\d.]+)\s*$/.exec(d.trim()); const sv = /(-?[\d.]+)\s*$/.exec(sp.trim())
    ok(`${w}: Angriffsschaden ${s.item.attack_damage}`, dv && Math.abs(+dv[1] - s.item.attack_damage) < 0.01, d)
    ok(`${w}: Angriffstempo ${s.item.attack_speed}`, sv && Math.abs(+sv[1] - s.item.attack_speed) < 0.01, sp)
  }

  // ---------------------------------------------------------------- Faehigkeiten mit Schaden / Effekten
  const T = []   // [Waffe, Faehigkeit, Ausloeser, Abstand, Wartezeit ms, erlaubte Soll-Schaeden (Funktion der Vorgabe), min. Treffer, Zusatzpruefung]
  T.push(['blutmond_katana', 'iaido', 'SR', 2, 1500, s => [s.damage]])   // Bot folgt dem Dash nicht immer -> Ziel nah
  T.push(['dragons_crossbow', 'feuerpfeil', 'R', 7, 4500, (s, all) => [s.damage, all.hoellenfeuer.damage_per_second], 1, async (from, all) => {
    const burn = dmgLines(from).filter(h => Math.abs(h.soll - all.hoellenfeuer.damage_per_second) < 0.01).length
    ok(`dragons_crossbow/hoellenfeuer: brennt ${all.hoellenfeuer.seconds} s (${all.hoellenfeuer.seconds} Treffer zu ${all.hoellenfeuer.damage_per_second})`, burn === all.hoellenfeuer.seconds, `${burn} Brand-Treffer`)
  }])
  T.push(['dragons_crossbow', 'meteor', 'F', 6, 3500, (s, all) => [s.damage, all.hoellenfeuer.damage_per_second], 1, null, -0.2])
  T.push(['donnerhammer', 'blitzschlag', 'R', 8, 2000, s => [s.damage], 1, async (from, all) => {
    const st = stunLines(from, 'TestBot2')
    ok(`donnerhammer/blitzschlag: betaeubt ${all.blitzschlag.stun_ticks} Ticks`, st.includes(all.blitzschlag.stun_ticks), st.join(', ') || 'keine Betaeubung')
  }])
  T.push(['poseidons_trident', 'flutwelle', 'R', 5, 2500, s => [s.damage], 1, async (from, all) => {
    const e = await effectsOf('TestBot2')
    ok('poseidons_trident/flutwelle: verlangsamt', !!e.slowness, e.slowness ? `Stufe ${e.slowness.amp + 1}, noch ${e.slowness.dur} Ticks (Vorgabe ${all.flutwelle.slow_seconds} s)` : 'keine Verlangsamung')
  }])
  T.push(['poseidons_trident', 'mahlstrom', 'F', 6, 6000, s => [s.damage_per_second, s.final_damage], 3, async (from, all) => {
    const h = dmgLines(from)
    const fin = h.filter(x => Math.abs(x.soll - all.mahlstrom.final_damage) < 0.01).length
    const dps = h.filter(x => Math.abs(x.soll - all.mahlstrom.damage_per_second) < 0.01).length
    ok(`poseidons_trident/mahlstrom: ${all.mahlstrom.seconds} s Sog + Schlussschaden`, fin === 1 && dps >= all.mahlstrom.seconds - 1, `${dps} x ${all.mahlstrom.damage_per_second}, ${fin} x ${all.mahlstrom.final_damage}`)
  }])
  T.push(['bergspalter', 'stun_slam', 'SR', 3, 2000, s => [s.damage], 1, async (from, all) => {
    const st = stunLines(from, 'TestBot2')
    ok(`bergspalter/stun_slam: betaeubt ${all.stun_slam.stun_ticks} Ticks`, st.includes(all.stun_slam.stun_ticks), st.join(', ') || 'keine Betaeubung')
  }])
  T.push(['bergspalter', 'yeet', 'F', 3, 2000, s => [s.damage]])
  T.push(['chronos_zepter', 'zeitkette', 'F', 6, 2500, s => [s.damage], 1, null, 1.2, true])
  T.push(['chronos_zepter', 'zeitfessel', 'SR', 6, 1200, null, 0, async (from, all) => {
    const st = stunLines(from, 'TestBot2')
    ok(`chronos_zepter/zeitfessel: friert ${all.zeitfessel.duration_ticks} Ticks ein`, st.includes(all.zeitfessel.duration_ticks), st.join(', ') || 'nicht eingefroren')
  }])
  T.push(['frost_scythe', 'frost_nova', 'R', 3, 1500, s => [s.damage], 1, async (from, all) => {
    const e = await effectsOf('TestBot2')
    ok(`frost_scythe/frost_nova: verlangsamt ${all.frost_nova.duration} s`, !!e.slowness && e.slowness.dur <= all.frost_nova.duration * 20 + 2 && e.slowness.dur >= all.frost_nova.duration * 20 - 60,
      e.slowness ? `Stufe ${e.slowness.amp + 1}, noch ${e.slowness.dur} Ticks` : 'keine Verlangsamung')
  }])
  T.push(['frost_scythe', 'scythe_throw', 'SR', 5, 5000, s => [s.damage]])
  // zuletzt: markiert das Ziel 15 s (+10 % Schaden), das wuerde die anderen Messungen verfaelschen
  T.push(['shadow_blade', 'dagger_slash', 'R', 6, 2500, s => [s.damage], 1, async (from, all) => {
    checkEffect('shadow_blade/dagger_slash', await effectsOf('TestBot2'), 'blindness', 0, all.dagger_slash.blind_seconds * 20, 80)
  }])

  for (const [w, key, kind, dist, wait, dmgFn, minHits = 1, extra = null, dy = 1.2, noCdRetry = false] of T) {
    const all = spec(w).ab
    const s = all[key]
    const label = `${w}/${key}`
    await resetAttacker(w)
    await resetVictim(dist)
    await aimVictim(dy)
    const from = log().length
    await trigger(kind)
    await sleep(wait)
    await sync()
    for (const l of log().slice(from).filter(l => /-Debug\]/.test(l)).slice(0, 12)) results.push('     ' + l.replace(/^.*?\]: /, '').slice(0, 180))
    if (dmgFn) checkHits(label, dmgLines(from), dmgFn(s, all), minHits)
    if (extra) await extra(from, all)
    if (!noCdRetry) await checkCooldown(label, `${w}:${key}`, kind, s.cooldown, from)
    else {
      await sync()
      const u = usedLines(from, `${w}:${key}`); const m = u.length ? /Abklingzeit (\d+) s/.exec(u[0]) : null
      ok(`${label}: Abklingzeit ${s.cooldown} s`, !!m && +m[1] === s.cooldown, u[0] ? u[0].replace(/^.*\[Faehigkeit-Debug\] /, '') : 'nicht ausgeloest')
    }
  }

  // ---------------------------------------------------------------- Faehigkeiten ohne Schaden (Wirkung auf sich selbst)
  {
    // Blutmond-Rausch: Tempo II + Eile III
    const all = spec('blutmond_katana').ab
    await resetAttacker('blutmond_katana'); const from = log().length
    await trigger('F'); await sleep(600)
    const e = await effectsOf('TestBot')
    checkEffect('blutmond_katana/blutmond_rausch', e, 'speed', 1, all.blutmond_rausch.duration * 20, 40)
    checkEffect('blutmond_katana/blutmond_rausch', e, 'haste', 2, all.blutmond_rausch.duration * 20, 40)
    await checkCooldown('blutmond_katana/blutmond_rausch', 'blutmond_katana:blutmond_rausch', 'F', all.blutmond_rausch.cooldown, from)
  }
  {
    // Parade: blockt, Angreifer 0,5 s betaeubt, Parierender kann nicht angreifen
    const all = spec('blutmond_katana').ab
    await resetAttacker('blutmond_katana'); await resetVictim(2)
    // ohne Ruestung, Absorption und Resistenz, damit auch ein schwacher Schlag sichtbar waere
    con('clear TestBot2'); con('effect clear TestBot2'); con('give TestBot2 iron_sword 1'); await sleep(800); b.setQuickBarSlot(0)
    const from = log().length
    await trigger('R'); await sleep(800)
    const hpA = a.health
    const ae = b.players.TestBot && b.players.TestBot.entity
    if (ae) { await b.lookAt(ae.position.offset(0, 1.2, 0), true); b.attack(ae) }
    await sleep(800)
    ok('blutmond_katana/parade: Treffer wird geblockt', a.health >= hpA, `Leben ${hpA} -> ${a.health}`)
    await sync()
    const st = stunLines(from, 'TestBot2')
    ok(`blutmond_katana/parade: Angreifer ${all.parade.stun_ticks} Ticks betaeubt`, st.includes(all.parade.stun_ticks), st.join(', ') || 'keine Betaeubung')
    const hpB = b.health
    await aimVictim(); a.attack(victimEntity()); await sleep(800)
    ok('blutmond_katana/parade: man kann waehrend der Parade nicht angreifen', b.health >= hpB, `Leben Ziel ${hpB} -> ${b.health}`)
    await checkCooldown('blutmond_katana/parade', 'blutmond_katana:parade', 'R', all.parade.cooldown, from)
  }
  {
    // Bergspalter: Schadensimmunitaet (Resistenz X) und Zweihand-Passiv (Resistenz I)
    const all = spec('bergspalter').ab
    await resetAttacker('bergspalter'); await sleep(1500)
    const passive = await effectsOf('TestBot')
    ok('bergspalter/zweihand: Resistenz I solange im Inventar', passive.resistance && passive.resistance.amp === (all.zweihand.resistance_level || 1) - 1, passive.resistance ? `Stufe ${passive.resistance.amp + 1}` : 'keine Resistenz')
    const from = log().length
    await trigger('R'); await sleep(600)
    checkEffect('bergspalter/damage_immunity', await effectsOf('TestBot'), 'resistance', 9, all.damage_immunity.duration * 20, 40)
    await checkCooldown('bergspalter/damage_immunity', 'bergspalter:damage_immunity', 'R', all.damage_immunity.cooldown, from)
  }
  for (const [w, key, kind] of [['shadow_blade', 'shadow_leap', 'SR'], ['chronos_zepter', 'zeitstopp', 'R'], ['donnerhammer', 'statische_ladung', 'SR']]) {
    const all = spec(w).ab
    await resetAttacker(w); await resetVictim(2.5)
    await aimVictim()
    const from = log().length
    await trigger(kind); await sleep(800)
    await checkCooldown(`${w}/${key}`, `${w}:${key}`, kind, all[key].cooldown, from)
    if (key === 'statische_ladung') {
      // naechste 3 normale Treffer bekommen den Bonus
      const n = log().length
      for (let i = 0; i < 4; i++) { pin(); await sleep(250); await aimVictim(); a.attack(victimEntity()); await sleep(1050) }
      await sync()
      const bonus = log().slice(n).filter(l => /\[Faehigkeit-Debug\] TestBot statische_ladung Bonus \+([\d.]+)/.test(l))
      const val = bonus.length ? +/Bonus \+([\d.]+)/.exec(bonus[0])[1] : NaN
      ok(`donnerhammer/statische_ladung: ${all.statische_ladung.hits} Treffer mit +${all.statische_ladung.bonus_damage}`, bonus.length === all.statische_ladung.hits && val === all.statische_ladung.bonus_damage, `${bonus.length} Bonus-Treffer, +${val}`)
    }
  }

  // ---------------------------------------------------------------- Frost-Sense: Cyclone-Spin nach 5 Treffern, Combo haelt 1,5 s
  {
    const all = spec('frost_scythe').ab
    const cs = all.cyclone_spin
    await resetAttacker('frost_scythe'); await resetVictim(2.2)
    let from = log().length
    for (let i = 0; i < cs.combo; i++) { pin(); await sleep(200); await aimVictim(); a.attack(victimEntity()); await sleep(450) }
    await sleep(600)
    await sync()
    let spin = dmgLines(from).filter(h => Math.abs(h.soll - cs.damage) < 0.01)
    ok(`frost_scythe/cyclone_spin: nach ${cs.combo} Treffern Wirbel mit ${cs.damage} Schaden`, spin.length >= 1, `${spin.length} Wirbel-Treffer`)
    if (spin.length) checkHits('frost_scythe/cyclone_spin', spin, [cs.damage])
    await resetVictim(2.2)
    from = log().length
    for (let i = 0; i < cs.combo - 1; i++) { pin(); await sleep(200); await aimVictim(); a.attack(victimEntity()); await sleep(450) }
    await sleep(cs.combo_window_seconds * 1000 + 600)            // Combo verfaellt
    pin(); await sleep(200); await aimVictim(); a.attack(victimEntity()); await sleep(900)
    await sync()
    spin = dmgLines(from).filter(h => Math.abs(h.soll - cs.damage) < 0.01)
    ok(`frost_scythe/cyclone_spin: Combo nach ${cs.combo_window_seconds} s weg`, spin.length === 0, `${spin.length} Wirbel-Treffer (erwartet 0)`)
  }

  a.quit(); b.quit()
  await sleep(1000)
  fs.writeFileSync('results.txt', results.join('\n') + '\n')
  console.log('\n==== Ergebnis ====\n' + results.join('\n'))
  process.exit(failed ? 1 : 0)
}

main().catch(e => {
  console.error('Test abgebrochen:', e)
  fs.writeFileSync('results.txt', results.join('\n') + `\nFAIL Abbruch: ${e.message}\n`)
  process.exit(1)
})
