// In-Game-Test: echte Paper-Server-Instanz + Mineflayer-Bots.
// Prueft: Resourcepack kommt bei jedem Beitritt an (und ist herunterladbar), Altar-Entities (keine Doppelten,
// auch nach /a load), Schmieden (Waffe weg, Teile fallen), Cooldown-Befehle, Konsole ohne Fehler.
const mineflayer = require('mineflayer')
const http = require('http')
const crypto = require('crypto')
const fs = require('fs')

const HOST = '127.0.0.1'
const PORT = 25565
const VERSION = process.env.MC_VERSION || '1.21.11'
const PACK = process.env.PACK_ZIP
const results = []
let failed = false

function ok (name, cond, info = '') {
  results.push(`${cond ? 'OK  ' : 'FAIL'} ${name}${info ? ' - ' + info : ''}`)
  console.log(results[results.length - 1])
  if (!cond) failed = true
}
const sleep = ms => new Promise(r => setTimeout(r, ms))

function join (name) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: HOST, port: PORT, username: name, version: VERSION, auth: 'offline' })
    bot.chatLog = []
    bot.packs = []
    bot.on('messagestr', m => { bot.chatLog.push(m); console.log(`[${name} chat] ${m}`) })
    bot.on('resourcePack', (a, b) => {
      // je nach Version (url, uuid) oder (uuid, url)
      const url = String(a).startsWith('http') ? a : b
      bot.packs.push(url)
      console.log(`[${name}] Resourcepack erhalten: ${url}`)
      bot.acceptResourcePack()
    })
    bot.once('spawn', () => resolve(bot))
    bot.once('kicked', r => reject(new Error(`${name} gekickt: ${JSON.stringify(r)}`)))
    bot.once('error', reject)
    setTimeout(() => reject(new Error(`${name}: Timeout beim Beitritt`)), 60000)
  })
}

function download (url) {
  return new Promise((resolve, reject) => {
    http.get(url, res => {
      const chunks = []
      res.on('data', c => chunks.push(c))
      res.on('end', () => resolve(Buffer.concat(chunks)))
    }).on('error', reject)
  })
}

async function waitFor (fn, ms, step = 250) {
  const end = Date.now() + ms
  while (Date.now() < end) {
    if (fn()) return true
    await sleep(step)
  }
  return fn()
}

function near (bot, pos, r) {
  return Object.values(bot.entities).filter(e => e !== bot.entity && e.position && e.position.distanceTo(pos) <= r)
}
function count (bot, pos, r, type) { return near(bot, pos, r).filter(e => e.name === type).length }

async function cmd (bot, c, wait = 1500) {
  console.log(`[${bot.username}] /${c}`)
  bot.chat('/' + c)
  await sleep(wait)
}

async function main () {
  const expectedHash = crypto.createHash('sha1').update(fs.readFileSync(PACK)).digest('hex')

  // ---------------------------------------------------------------- Resourcepack bei mehreren Beitritten
  const a = await join('TestBot')
  const b = await join('TestBot2')
  for (const bot of [a, b]) {
    const got = await waitFor(() => bot.packs.length > 0, 20000)
    ok(`Resourcepack an ${bot.username} gesendet`, got, bot.packs[0] || 'nichts empfangen')
    if (got) {
      const data = await download(bot.packs[0])
      const h = crypto.createHash('sha1').update(data).digest('hex')
      ok(`Resourcepack fuer ${bot.username} herunterladbar und korrekt`, h === expectedHash, `${data.length} Bytes`)
    }
  }
  ok('GUI-Hinweis beim Beitritt im Chat', await waitFor(() => a.chatLog.some(m => /GUI/.test(m)), 10000), a.chatLog.find(m => /GUI/.test(m)) || '')
  // Neu-Beitritt (Problem: Pack kam nicht bei allen an)
  b.quit(); await sleep(2000)
  const b2 = await join('TestBot2')
  ok('Resourcepack nach erneutem Beitritt gesendet', await waitFor(() => b2.packs.length > 0, 20000))
  b2.quit()

  // ---------------------------------------------------------------- Werkbank-Rezepte (auch nach Datapack-Neuladen)
  const recipeOk = async (label) => {
    a.chatLog.length = 0
    await cmd(a, 'recipe give TestBot artifactsmp-plugin:northstar', 1500)
    const txt = a.chatLog.join(' | ')
    ok(label, /unlocked|freigeschaltet|already|bereits|recipe/i.test(txt) && !/unknown|unbekannt|invalid|incorrect/i.test(txt), txt)
  }
  await recipeOk('Zwischen-Item-Rezept vorhanden')
  if (process.env.CONSOLE) {
    fs.appendFileSync(process.env.CONSOLE, 'minecraft:reload\n')     // wie ein Datapack-Plugin beim Start
    await sleep(15000)
    await recipeOk('Rezept nach Datapack-Neuladen wieder da')
  }

  // ---------------------------------------------------------------- Altar setzen und zaehlen
  await cmd(a, 'gamemode creative')
  await cmd(a, 'tp TestBot 8 -60 8')
  await cmd(a, 'a altar remove all')
  await cmd(a, 'a altar reset all')
  await cmd(a, 'a altar place shadow_blade', 3000)
  const pos = a.entity.position.clone()
  const expectDisplays = 1 + 1 + 5 + 1 + 1 + 8 + 1 + 1 + 1   // Sockel + Waffe + 18 bewegliche Teile
  let d1 = count(a, pos, 6, 'item_display')
  ok('Shadow-Altar: alle Anzeige-Entities da', d1 === expectDisplays, `${d1} von ${expectDisplays}`)
  ok('Shadow-Altar: genau 1 Interaction', count(a, pos, 6, 'interaction') === 1)
  ok('Shadow-Altar: feste Hitbox (Shulker) da', count(a, pos, 6, 'shulker') === 1)

  // Leuchtstrahl: aus der Ferne sichtbar, innerhalb von 16 Bloecken ausgeblendet
  await cmd(a, 'tp TestBot 56 -60 8', 3000)
  const far = count(a, pos, 6, 'item_display')
  ok('Leuchtstrahl aus 48 Bloecken sichtbar', far === expectDisplays + 1, `${far} Anzeige-Entities (erwartet ${expectDisplays + 1})`)
  await cmd(a, 'tp TestBot 28 -60 8', 3000)
  const mid = count(a, pos, 6, 'item_display')
  ok('Leuchtstrahl in 20 Bloecken noch ausgeblendet (Grenze 24)', mid === expectDisplays, `${mid}`)
  await cmd(a, 'tp TestBot 8.5 -60 8.5', 3000)
  const nearCount = count(a, pos, 6, 'item_display')
  ok('Leuchtstrahl in der Naehe ausgeblendet', nearCount === expectDisplays, `${nearCount}`)

  await cmd(a, 'a load', 6000)
  let d2 = count(a, pos, 6, 'item_display')
  ok('Nach /a load keine doppelten Altar-Teile', d2 === expectDisplays, `${d2} von ${expectDisplays}`)
  ok('Nach /a load genau 1 Shulker', count(a, pos, 6, 'shulker') === 1)

  // bewegen sich die Teile? (Positionen/Metadaten aendern sich -> wir pruefen ueber 2 Sekunden auf Metadaten-Updates)
  let updates = 0
  const onMeta = e => { if (e.name === 'item_display' && e.position.distanceTo(pos) < 6) updates++ }
  a.on('entityUpdate', onMeta)
  await sleep(3000)
  a.removeListener('entityUpdate', onMeta)
  ok('Altar-Teile werden animiert', updates > 20, `${updates} Updates in 3 s`)

  // ---------------------------------------------------------------- Schmieden
  await cmd(a, 'clear TestBot')
  await cmd(a, 'give TestBot player_head 3')
  await cmd(a, 'give TestBot echo_shard 16')
  await cmd(a, 'give TestBot silence_armor_trim_smithing_template 2')
  await cmd(a, 'a item give shadow_essence TestBot 1')
  const inter = near(a, pos, 6).find(e => e.name === 'interaction')
  a.chatLog.length = 0
  if (inter) {
    await a.lookAt(inter.position.offset(0, 1, 0))
    a.activateEntity(inter)
  }
  await sleep(6000)
  const hasWeapon = a.inventory.items().some(i => i.name === 'netherite_sword' || i.name === 'diamond_sword' || /shadow/i.test(JSON.stringify(i.nbt || i.components || '')))
  ok('Schmieden: Waffe erhalten', hasWeapon, a.inventory.items().map(i => i.name).join(','))
  await sleep(2000)
  const d3 = count(a, pos, 6, 'item_display')
  ok('Nach dem Schmieden: Waffe vom Altar entfernt', d3 === expectDisplays - 1, `${d3}`)
  const movers = near(a, pos, 6).filter(e => e.name === 'item_display')
  ok('Nach dem Schmieden: keine doppelten Teile', d3 <= expectDisplays)

  // ---------------------------------------------------------------- Waffen-Rezepte aus der config.yml (weapon_recipes)
  {
    const dir = require('path').join(require('path').dirname(process.env.SERVER_LOG), 'plugins', 'ArtifactSMP-plugin')
    const cfgFile = dir + '/config.yml', altFile = dir + '/altars.yml'
    const read = f => fs.readFileSync(f, 'utf8')
    const block = (c, id) => (c.match(new RegExp(`^  ${id}:.*\\n(?: +- .*\\n)*`, 'm')) || [''])[0]
    const withRecipe = (c, id, lines) => c.replace(block(c, id), `  ${id}:\n` + lines.map(l => `    - ${l}\n`).join(''))
    const cfg0 = read(cfgFile), alt0 = read(altFile)
    const kat = block(cfg0, 'blutmond_katana')
    ok('Rezepte: Blutmond-Katana braucht 2 verzauberte Goldaepfel statt Netheritschwert', /ENCHANTED_GOLDEN_APPLE: 2/.test(kat) && !/NETHERITE_SWORD/.test(kat), kat.replace(/\n/g, ' '))
    await cmd(a, 'tp TestBot 8 -60 40', 2000)
    await cmd(a, 'a altar place frost_scythe', 3000)
    const at = a.entity.position.clone()
    const click = async ms => {
      a.chatLog.length = 0
      const h = near(a, at, 6).find(e => e.name === 'interaction')
      if (h) {
        await a.lookAt(h.position.offset(0, 1, 0))
        a.activateEntity(h)
      }
      await sleep(ms)
      return a.chatLog.join(' | ')
    }
    const load = async c => { fs.writeFileSync(cfgFile, c); a.chatLog.length = 0; await cmd(a, 'a load', 5000); return a.chatLog.join(' | ') }

    // eigenes Rezept in allen erlaubten Schreibweisen, 0 = Zutat faellt weg
    await load(withRecipe(cfg0, 'frost_scythe', ['dirt: 2', '3x Stone', 'custom:storm_core', 'BLUE_ICE: 0']))
    await cmd(a, 'clear TestBot')
    const shown = await click(1500)
    ok('Rezepte: eigenes Rezept aus der Config gilt am Altar', ['(0/2)', '(0/3)', '(0/1)'].every(x => shown.includes(x)) && (shown.match(/\(0\//g) || []).length === 3, shown.slice(0, 260))
    await cmd(a, 'give TestBot dirt 5')
    await cmd(a, 'give TestBot stone 3')
    await cmd(a, 'a item give storm_core TestBot 1')
    const done = await click(6500)
    const left = a.inventory.items().map(i => i.name + ':' + i.count)
    ok('Rezepte: Schmieden mit eigenem Rezept', left.includes('dirt:3') && !left.some(x => x.startsWith('stone:')) && left.length === 2, left.join(',') + ' ' + done.slice(0, 120))
    await cmd(a, 'a altar reset frost_scythe', 1500)

    // Tippfehler: Standardrezept gilt, /a load nennt den Eintrag
    const typo = await load(withRecipe(cfg0, 'frost_scythe', ['DIRT: 1', 'NETHERIT_INGOT: 4']))
    await cmd(a, 'clear TestBot')
    const std = await click(1500)
    ok('Rezepte: Tippfehler wird gemeldet, Standardrezept gilt', /frost_scythe: NETHERIT_INGOT/.test(typo) && ['(0/1)', '(0/64)', '(0/16)', '(0/32)', '(0/3)'].every(x => std.includes(x)), typo.slice(0, 200) + ' || ' + std.slice(0, 200))

    // alte altars.yml (bis 2.0.45): eigene Rezepte ziehen in die config.yml um
    const w = '    max_crafts: 1\n    ingredients:\n'
    fs.writeFileSync(altFile, 'config_version: 4\nbroadcast: true\nweapons:\n  blutmond_katana:\n' + w + '      custom:blood_infused_netherite: 3\n      NETHERITE_SWORD: 1\n      IRON_BLOCK: 5\n  frost_scythe:\n    max_crafts: 7\n    ingredients:\n      DIRT: 9\n')
    await load(cfg0.replace(/^weapon_recipes:\n(?:  .*\n)+/m, ''))
    const c4 = read(cfgFile), a4 = read(altFile), mk = block(c4, 'blutmond_katana'), mf = block(c4, 'frost_scythe'), md = block(c4, 'donnerhammer')
    ok('Rezepte: Umzug aus der alten altars.yml uebernimmt eigene Werte', /ENCHANTED_GOLDEN_APPLE: 2/.test(mk) && /IRON_BLOCK: 5/.test(mk) && !/NETHERITE_SWORD|REDSTONE/.test(mk) && /DIRT: 9/.test(mf) && !/BLUE_ICE/.test(mf) && /HEAVY_CORE: 1/.test(md)
      && !/ingredients/.test(a4) && /max_crafts: 7/.test(a4), (mk + mf + '||' + a4.slice(-200)).replace(/\n/g, ' '))

    fs.writeFileSync(altFile, alt0)
    await load(cfg0)
    await click(1500)
    ok('Rezepte: Standard wiederhergestellt', read(cfgFile) === cfg0 && a.chatLog.join('').includes('(0/64)'))
    await cmd(a, 'a altar remove frost_scythe')
    await cmd(a, 'clear TestBot')
    await cmd(a, 'tp TestBot 8.5 -60 8.5', 2000)
  }

  // ---------------------------------------------------------------- Cooldown-Befehle
  a.chatLog.length = 0
  await cmd(a, 'a cooldown aus TestBot')
  await cmd(a, 'a cooldown show')
  await cmd(a, 'a cooldown status')
  ok('Cooldown-Befehle antworten', a.chatLog.some(m => /Abklingzeit|cooldown/i.test(m)), a.chatLog.join(' | '))
  await cmd(a, 'a cooldown an TestBot')
  await cmd(a, 'a cooldown show')

  // ---------------------------------------------------------------- Fundorte aus einer frueheren Welt (run.sh legt sie an) zaehlen nicht
  a.chatLog.length = 0
  await cmd(a, 'a waffe wo', 1500)
  const oldWo = a.chatLog.filter(m => / - .*\[\d+\/\d+\]/.test(m))
  ok('/a waffe wo: Fundorte aus einer frueheren Welt werden ignoriert', oldWo.length === 8 && !oldWo.some(m => /9999|LOST|VERLOREN/.test(m)), oldWo.filter(m => /9999|LOST/.test(m)).join(' | '))

  // ---------------------------------------------------------------- Waffen geben (alle 8)
  for (const w of ['blutmond_katana', 'dragons_crossbow', 'donnerhammer', 'shadow_blade', 'poseidons_trident', 'bergspalter', 'chronos_zepter', 'frost_scythe']) {
    await cmd(a, `a waffe give ${w} TestBot`, 600)
  }
  await sleep(1000)
  ok('Alle 8 Waffen gegeben', a.inventory.items().length >= 8, `${a.inventory.items().length} Items`)

  // ---------------------------------------------------------------- /a waffe wo, Admin-Menue, /rezepte mit Waffen-Status
  a.chatLog.length = 0
  await cmd(a, 'a waffe wo', 2500)
  const woLines = a.chatLog.filter(m => / - .*\[\d+\/\d+\]/.test(m))
  ok('/a waffe wo: alle 8 Waffen gelistet', woLines.length === 8, `${woLines.length} Zeilen`)
  ok('/a waffe wo: Waffen beim Spieler gefunden', woLines.filter(m => /(held by|bei) TestBot/.test(m)).length >= 8, woLines.slice(0, 2).join(' | '))
  const openMenu = async (c) => {
    const w = new Promise(resolve => { a.once('windowOpen', resolve); setTimeout(() => resolve(null), 6000) })
    await cmd(a, c, 300)
    return await w
  }
  let win = await openMenu('a menu')
  const menuIcons = win ? [10, 12, 14, 16, 28, 30, 32, 34].filter(i => win.slots[i] && win.slots[i].name === 'paper').length : 0
  ok('Admin-Menue: 8 Waffen', menuIcons === 8, win ? `${menuIcons} Symbole` : 'kein Fenster')
  if (win) a.closeWindow(win)
  await sleep(500)
  win = await openMenu('rezepte')
  const recIcons = win ? [36, 37, 38, 39, 41, 42, 43, 44].filter(i => win.slots[i] && win.slots[i].name === 'paper').length : 0
  ok('/rezepte: Waffen-Status fuer 8 Waffen', recIcons === 8 && win.slots[40] && win.slots[40].name === 'nether_star', win ? `${recIcons} Waffen` : 'kein Fenster')
  if (win) {
    const sb = JSON.stringify(win.slots[36 + 5] || '') + JSON.stringify(win.slots.filter(Boolean).map(i => i.components || i.nbt || ''))
    ok('/rezepte: geschmiedete Waffe als vergeben markiert', /Already forged|Bereits geschmiedet/.test(sb), '')
    a.closeWindow(win)
  }
  await sleep(500)


  // ---------------------------------------------------------------- Mace: Smash aus 8 Bloecken gegen volle Diamant-Ruestung Schutz IV
  const con = c => { console.log('[Konsole] ' + c); fs.appendFileSync(process.env.CONSOLE, c + '\n') }
  const raw8 = fin => { let lo = 0, hi = 2000; for (let i = 0; i < 80; i++) { const m = (lo + hi) / 2; const ar = Math.min(20, Math.max(4, 20 - m / 4)); (m * (1 - ar / 25) * 0.36 < fin) ? lo = m : hi = m } return (lo + hi) / 2 }
  const curve = (f, d) => 9 + (f <= 3 ? 4 * f : f <= 8 ? 12 + 2 * (f - 3) : 22 + (f - 8)) + d * 0.5 * f
  // Bresche senkt die Ruestungswirkung um 0,15 je Stufe (abgezogen vom Ruestungsanteil)
  const after = (raw, breach = 0) => raw * (1 - Math.max(0, Math.min(20, Math.max(4, 20 - raw / 4)) / 25 - 0.15 * breach)) * 0.36
  if (process.env.CONSOLE) {
    // Superflach-Welt: Schleime spawnen und stoeren die Messungen (Unverwundbarkeits-Zeit, Tod)
    con('gamerule doMobSpawning false'); con('gamerule spawn_mobs false'); con('kill @e[type=slime]')
    const v = await join('TestBot3')
    global.__v = v
    await sleep(5000)     // erst ankommen lassen (Resourcepack, Spawn-Fall), sonst verfaelscht ein frischer Treffer die erste Messung
    con('effect give TestBot3 instant_health 1 10')
    await sleep(1500)
    const smashTest = async (attacker, label, maceItem, hearts, density, breach = 0) => {
      con(`gamemode survival ${attacker.username}`); con('gamemode survival TestBot3')
      con(`clear ${attacker.username}`); con(`give ${attacker.username} ${maceItem}`)
      con(`effect give ${attacker.username} resistance 30 4 true`)
      con('kill @e[type=slime]'); con('effect clear TestBot3'); con('tp TestBot3 30 -60 30')
      for (const [slot, it] of [['head', 'diamond_helmet'], ['chest', 'diamond_chestplate'], ['legs', 'diamond_leggings'], ['feet', 'diamond_boots']]) {
        con(`item replace entity TestBot3 armor.${slot} with ${it}[enchantments={protection:4}]`)
      }
      con('effect give TestBot3 instant_health 1 10')
      con('effect give TestBot3 fire_resistance 30 0 true')     // Mace #1 hat Verbrennung: Feuer soll die Messung nicht verfaelschen
      await sleep(2500)
      attacker.setQuickBarSlot(0)
      const before = v.health
      let minHealth = before
      const onHealth = () => { minHealth = Math.min(minHealth, v.health) }   // tiefster Wert (danach heilt Saettigung schnell nach)
      v.on('health', onHealth)
      con(`tp ${attacker.username} 31 -52 30`)
      await sleep(300)
      const victim = attacker.players.TestBot3 && attacker.players.TestBot3.entity
      let hit = false
      await new Promise(resolve => {
        const t0 = Date.now()
        const onTick = () => {
          const y = attacker.entity.position.y
          if (!hit && victim && attacker.entity.velocity.y < 0 && y - (-60) < 1.2) {
            hit = true
            attacker.attack(victim)
          }
          if (hit || Date.now() - t0 > 5000) { attacker.removeListener('physicsTick', onTick); resolve() }
        }
        attacker.on('physicsTick', onTick)
      })
      await sleep(1500)
      v.removeListener('health', onHealth)
      console.log(`[Mace-Test] ${label}: hit=${hit} victim=${!!victim} hand=${attacker.heldItem && attacker.heldItem.name} pos=${attacker.entity.position} healthVorher=${before} tiefster=${minHealth} jetzt=${v.health}`)
      const dealt = before - minHealth
      const log = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Mace-Debug]') && l.includes(attacker.username) && l.includes(' Fall '))
      const last = log[log.length - 1] || ''
      const m = /Fall ([\d.]+)/.exec(last)
      const fall = m ? parseFloat(m[1]) : NaN
      const expected = after(raw8(hearts * 2) * curve(fall, density) / curve(6.6, density), breach)
      ok(`${label}: Treffer registriert`, hit && log.length > 0, last.replace(/^.*\[Mace-Debug\] /, ''))
      ok(`${label}: Schaden passt zur Formel (Fall ${isNaN(fall) ? '?' : fall.toFixed(2)})`, Math.abs(dealt - expected) < 0.6,
        `gemessen ${(dealt / 2).toFixed(2)} Herzen, erwartet ${(expected / 2).toFixed(2)} Herzen; Ziel bei 8 Bloecken Hoehe: ${hearts} Herzen`)
    }
    // nur nummerierte Streitkolben gibt es: Nr. 2 (Haltbarkeit III, Reparatur, Bresche I)
    await smashTest(a, 'Mace #2 (Bresche I)', 'mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":2}},enchantments={unbreaking:3,mending:1,breach:1}]', 2.5, 0, 1)
    const c2 = await join('TestBot2')
    await smashTest(c2, 'Verzauberter Mace #1', 'mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":1}},enchantments={density:5,wind_burst:1,fire_aspect:2,unbreaking:3,mending:1}]', 6.0, 5)
    // Bergspalter: Stun-Slam Abklingzeit 150 s (Datei auf dem Server)
    try {
      const yml = fs.readFileSync(require('path').join(require('path').dirname(process.env.SERVER_LOG), 'plugins', 'ArtifactSMP-plugin', 'bergspalter.yml'), 'utf8')
      const m = /stun_slam:[\s\S]*?cooldown:\s*(\d+)/.exec(yml)
      ok('Bergspalter: Stun-Slam Abklingzeit 150 s', m && m[1] === '150', m ? `cooldown ${m[1]}` : 'nicht gefunden')
    } catch (err) {
      ok('Bergspalter: Stun-Slam Abklingzeit 150 s', false, err.message)
    }
    // Waehrend der Abklingzeit (TestBot2 hat eben gesmasht) macht der Mace gar keinen Schaden
    {
      con('effect give TestBot3 instant_health 1 10'); con('tp TestBot2 31 -60 30')
      await sleep(1500)
      const hb = v.health
      const tv = c2.players.TestBot3 && c2.players.TestBot3.entity
      if (tv) { await c2.lookAt(tv.position.offset(0, 1.2, 0), true); c2.attack(tv) }
      await sleep(1000)
      const cl = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => /\[Mace-Debug\] Abklingzeit: Treffer von TestBot2 auf TestBot3 abgeblockt/.test(l))
      ok('Mace in der Abklingzeit: kein Schaden, kein Windstoss', cl.length > 0 && v.health >= hb, `Leben ${hb} -> ${v.health}, ${cl.length ? 'Treffer abgeblockt' : 'kein Abblock-Eintrag'}`)
    }
    // Amboss: Buch auf Streitkolben -> "Zu teuer!" (Kosten 40, kein Ergebnis)
    try {
      con('gamemode survival TestBot2'); con('clear TestBot2'); con('tp TestBot2 36 -60 36')
      con('setblock 36 -60 38 anvil[facing=north]')
      con('give TestBot2 mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":2}}]')
      con('give TestBot2 enchanted_book[stored_enchantments={sharpness:5}]')
      con('experience add TestBot2 100 levels')
      await sleep(2000)
      let cost = -1
      const onProp = (pk) => { if (pk.property === 0) cost = pk.value }
      c2._client.on('craft_progress_bar', onProp); c2._client.on('window_data', onProp)
      const win = await c2.openBlock(c2.blockAt(new (require('vec3'))(36, -60, 38)))
      const slotOf = (name) => win.slots.findIndex((it, i) => i >= 3 && it && it.name === name)
      await c2.moveSlotItem(slotOf('mace'), 0)
      await c2.moveSlotItem(slotOf('enchanted_book'), 1)
      await sleep(1500)
      const result = win.slots[2]
      ok('Amboss: Buch auf Streitkolben zeigt "Zu teuer!"', cost >= 40 && !result, `Kosten ${cost}, Ergebnis ${result ? result.name : 'keins'}`)
      c2.closeWindow(win)
      c2._client.removeListener('craft_progress_bar', onProp); c2._client.removeListener('window_data', onProp)
      await sleep(1000)                                             // der Server legt die Sachen aus dem Amboss erst zurueck
      con('setblock 36 -60 38 air'); con('clear TestBot2')
    } catch (err) {
      ok('Amboss: Buch auf Streitkolben zeigt "Zu teuer!"', false, 'Fehler: ' + err.message)
    }
    // Streitkolben ohne Nummer verschwinden; Shift-Klick mit 3 Kernen craftet genau EINEN nummerierten
    try {
      con('clear TestBot2'); con('give TestBot2 mace 1')
      await sleep(2500)
      ok('Streitkolben ohne Nummer wird entfernt', !c2.inventory.items().some(i => i.name === 'mace'), c2.inventory.items().map(i => i.name).join(', ') || 'Inventar leer')
      con('clear TestBot2'); con('tp TestBot2 36 -60 36'); con('setblock 36 -60 38 crafting_table')
      con('give TestBot2 heavy_core 3'); con('give TestBot2 breeze_rod 3')
      await sleep(2000)
      const win = await c2.openBlock(c2.blockAt(new (require('vec3'))(36, -60, 38)))
      const slotOf = (name) => win.slots.findIndex((it, i) => i >= 10 && it && it.name === name)
      await c2.moveSlotItem(slotOf('heavy_core'), 2)
      await c2.moveSlotItem(slotOf('breeze_rod'), 5)
      await sleep(1000)
      await c2.clickWindow(0, 0, 1)                       // Shift-Klick auf das Ergebnis
      await sleep(1500)
      c2.closeWindow(win)
      await sleep(1500)
      const maces = c2.inventory.items().filter(i => i.name === 'mace')
      const cores = c2.inventory.items().filter(i => i.name === 'heavy_core').reduce((n, i) => n + i.count, 0)
      const cl = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => /\[Mace-Debug\] TestBot2 craftet Streitkolben Nr\. 1 \(Shift-Klick\)/.test(l))
      ok('Shift-Klick mit 3 Kernen: genau 1 Streitkolben (Nr. 1)', maces.length === 1 && maces[0].count === 1 && cl.length === 1, `${maces.length} Streitkolben, ${cores} Kerne zurueck, Log: ${cl.length}`)
      con('setblock 36 -60 38 air'); con('clear TestBot2')
    } catch (err) {
      ok('Shift-Klick mit 3 Kernen: genau 1 Streitkolben (Nr. 1)', false, 'Fehler: ' + err.message)
    }
    // Mace-Verzauberungen sind fest: Nr. 1 wie im Bild, Nr. 2/3 nur Haltbarkeit III, Reparatur, Bresche I (zu viel wird entfernt)
    {
      const enchOf = async (who) => {
        a.chatLog.length = 0
        await cmd(a, `data get entity ${who} SelectedItem.components."minecraft:enchantments"`, 1000)
        return a.chatLog.find(m => /has the following|enchant/i.test(m)) || a.chatLog.join(' ')
      }
      con('clear TestBot2'); con('give TestBot2 mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":2}},enchantments={density:5,breach:4,sharpness:5}]')
      c2.setQuickBarSlot(0)
      await sleep(3000)
      const e2 = await enchOf('TestBot2')
      ok('Mace #2: genau Haltbarkeit III, Reparatur, Bresche I', /breach":\s*1/.test(e2) && /unbreaking":\s*3/.test(e2) && /mending":\s*1/.test(e2) && !/density|sharpness/.test(e2), e2.slice(0, 200))
      con('clear TestBot2'); con('give TestBot2 mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":1}}]')
      await sleep(3000)
      const e1 = await enchOf('TestBot2')
      ok('Mace #1: Dichte V, Windstoss I, Verbrennung II, Haltbarkeit III, Reparatur', /density":\s*5/.test(e1) && /wind_burst":\s*1/.test(e1) && /fire_aspect":\s*2/.test(e1) && /unbreaking":\s*3/.test(e1) && /mending":\s*1/.test(e1) && !/breach/.test(e1), e1.slice(0, 200))
      // jede Verzauberung je Streitkolben einzeln einstellbar (0 = nicht drauf), wirkt nach /a load auf fertige Streitkolben
      const cfgFile = require('path').join(require('path').dirname(process.env.SERVER_LOG), 'plugins', 'ArtifactSMP-plugin', 'config.yml')
      const cfg0 = fs.readFileSync(cfgFile, 'utf8')
      const ALL = ['density', 'breach', 'wind_burst', 'smite', 'bane_of_arthropods', 'fire_aspect', 'unbreaking', 'mending', 'vanishing_curse']
      const part = (s, nr) => { const m = new RegExp(`    mace_${nr}:.*\\n(?:      .*\\n)+`).exec(s); return m ? m[0] : '' }
      ok('Mace-Config: alle 9 Vanilla-Verzauberungen je Streitkolben', [1, 2, 3].every(n => ALL.every(k => new RegExp(`^      ${k}: \\d`, 'm').test(part(cfg0, n)))), part(cfg0, 2).replace(/\s+/g, ' ').slice(0, 200))
      const withLevels = (s, nr, lv) => s.replace(part(s, nr), Object.entries(lv).reduce((t, [k, v]) => t.replace(new RegExp(`(      ${k}: )\\d+`), `$1${v}`), part(s, nr)))
      const levels = async (nr, given) => {
        if (given) { con('clear TestBot2'); con(`give TestBot2 mace[custom_data={PublicBukkitValues:{"artifactsmp-plugin:mace_nr":${nr}}}]`) }
        await sleep(2500)
        const out = {}
        for (const k of ALL) {
          a.chatLog.length = 0
          await cmd(a, `data get entity TestBot2 SelectedItem.components."minecraft:enchantments"."minecraft:${k}"`, 400)
          const m = /data: (\d+)/.exec(a.chatLog.join(' ')); if (m) out[k] = Number(m[1])
        }
        return out
      }
      const same = (x, y) => ALL.every(k => (x[k] || 0) === (y[k] || 0))
      let cfg = withLevels(cfg0, 1, Object.fromEntries(ALL.map(k => [k, 0])))
      const want2 = { density: 2, breach: 4, wind_burst: 3, smite: 5, bane_of_arthropods: 1, fire_aspect: 1, unbreaking: 0, mending: 0, vanishing_curse: 1 }
      cfg = withLevels(cfg, 2, want2)
      await levels(2, true)
      fs.writeFileSync(cfgFile, cfg)
      await cmd(a, 'a load', 4000)
      const l2 = await levels(2, false), l1 = await levels(1, true), l3 = await levels(3, true)
      ok('Mace-Config: fertiger Streitkolben 2 passt sich nach /a load an', same(l2, want2), JSON.stringify(l2))
      ok('Mace-Config: Streitkolben 1 mit lauter Nullen ist ohne Verzauberung', same(l1, {}), JSON.stringify(l1))
      ok('Mace-Config: Streitkolben 3 bleibt unabhaengig von 2', same(l3, { unbreaking: 3, mending: 1, breach: 1 }), JSON.stringify(l3))
      // Tippfehler (Tabulator) in der config.yml: Datei bleibt, alte Werte gelten weiter
      const broken = cfg.replace('      density: 2', '\t  density: 2')
      fs.writeFileSync(cfgFile, broken)
      a.chatLog.length = 0
      await cmd(a, 'a load', 4000)
      const said = a.chatLog.join(' | ')
      const lb = await levels(2, true)
      ok('Config mit Tippfehler: Datei bleibt, alte Werte gelten, Zeile im Chat', broken !== cfg && fs.readFileSync(cfgFile, 'utf8') === broken && same(lb, want2) && /config\.yml (has a typo in line|hat in Zeile) \d+/.test(said), said.slice(0, 260))
      // alte Aufteilung (bis 2.0.37): eigene Werte werden uebernommen
      const oldCfg = cfg0.replace(/  enchantments:.*\n(?:    .*\n)+/, '  first_enchantments:\n    density: 4\n    smite: 1\n  other_enchantments:\n    breach: 2\n')
      fs.writeFileSync(cfgFile, oldCfg)
      await cmd(a, 'a load', 4000)
      const m1 = await levels(1, true), m3 = await levels(3, true)
      ok('Mace-Config: Werte aus der alten Aufteilung uebernommen', same(m1, { density: 4, smite: 1 }) && same(m3, { breach: 2 }) && !/first_enchantments|other_enchantments/.test(fs.readFileSync(cfgFile, 'utf8')), JSON.stringify([m1, m3]))
      fs.writeFileSync(cfgFile, cfg0)
      await cmd(a, 'a load', 4000)
      ok('Mace-Config: Standard wiederhergestellt', same(await levels(1, true), { density: 5, wind_burst: 1, fire_aspect: 2, unbreaking: 3, mending: 1 }))
      con('clear TestBot2')
    }

    // ---------------------------------------------------------------- Achievement "Master of the Artifacts": nur der Erste mit allen 8 Waffen
    {
      const W = ['bergspalter', 'blutmond_katana', 'chronos_zepter', 'frost_scythe', 'donnerhammer', 'shadow_blade', 'dragons_crossbow', 'poseidons_trident']
      const M = 'artifactsmp-plugin:master_of_the_artifacts'
      const has = async (who, adv = M) => {
        a.chatLog.length = 0
        await cmd(a, `execute if entity @a[name=${who},advancements={${adv}=true}]`, 700)
        return a.chatLog.some(m => /Test passed/.test(m))
      }
      let news = 0
      const count = m => { if (/completed the challenge.*Master of the Artifacts/.test(m)) news++ }
      a.on('messagestr', count)
      for (const n of ['TestBot', 'TestBot2']) { con(`clear ${n}`); con(`gamemode survival ${n}`) }
      await cmd(a, 'a achievement reset', 1500)
      news = 0
      ok('Achievement: Tab ArtifactSMP fuer alle sichtbar, Ziel noch offen', await has('TestBot', 'artifactsmp-plugin:root') && await has('TestBot2', 'artifactsmp-plugin:root') && !await has('TestBot') && !await has('TestBot2'))
      for (const w of W.slice(0, 7)) con(`a waffe give ${w} TestBot2`)
      con('a waffe give bergspalter TestBot2')                       // 8 Waffen, aber nur 7 verschiedene
      await sleep(2500)
      ok('Achievement: 7 verschiedene Waffen reichen nicht', !await has('TestBot2') && news === 0)
      con('gamemode creative TestBot2'); con(`a waffe give ${W[7]} TestBot2`)
      await sleep(2500)
      ok('Achievement: im Kreativmodus zaehlt es nicht', !await has('TestBot2') && news === 0)
      con('gamemode survival TestBot2')
      await sleep(2500)
      ok('Achievement: der Erste mit allen 8 Waffen bekommt es, eine Meldung im Chat', await has('TestBot2') && news === 1, `${news} Meldungen`)
      for (const w of W) con(`a waffe give ${w} TestBot`)
      await sleep(3000)
      ok('Achievement: der Zweite mit allen 8 Waffen bekommt es nicht', !await has('TestBot') && news === 1, `${news} Meldungen`)
      con(`advancement grant TestBot only ${M}`)
      await sleep(1500)
      ok('Achievement: auch per /advancement grant kein Zweiter', !await has('TestBot') && news === 1, `${news} Meldungen`)
      // Rezepte neu anmelden laesst den Server alle Achievements neu lesen: der Fortschritt seit dem letzten Speichern muss bleiben
      const cfgFile = require('path').join(require('path').dirname(process.env.SERVER_LOG), 'plugins', 'ArtifactSMP-plugin', 'config.yml')
      const cfg0 = fs.readFileSync(cfgFile, 'utf8')
      con('advancement revoke TestBot2 only minecraft:story/shiny_gear'); con('save-all'); await sleep(2500)
      con('advancement grant TestBot2 only minecraft:story/shiny_gear')
      fs.writeFileSync(cfgFile, cfg0.replace(/^ingredient_max_stack: \d+/m, 'ingredient_max_stack: 8'))
      await cmd(a, 'a load', 4000)
      ok('Achievements: /a load verwirft keinen Fortschritt', await has('TestBot2', 'minecraft:story/shiny_gear') && await has('TestBot2') && news === 1)
      fs.writeFileSync(cfgFile, cfg0)
      await cmd(a, 'a load', 4000)
      a.chatLog.length = 0
      await cmd(a, 'a achievement', 800)
      ok('Achievement: /a achievement nennt den Gewinner', a.chatLog.some(m => /Master of the Artifacts.*TestBot2/.test(m)), a.chatLog.join(' | '))
      con('clear TestBot2')
      await sleep(1500)                                             // erst muss die Konsole das Inventar geleert haben
      await cmd(a, 'a achievement reset', 2500)
      ok('Achievement: nach reset wieder frei, der Naechste bekommt es', !await has('TestBot2') && await has('TestBot') && news === 2, `${news} Meldungen`)
      a.removeListener('messagestr', count)
      con('clear TestBot'); await sleep(500)
    }

    // ---------------------------------------------------------------- /a waffe tracker: Leitstein-Kompass zur Waffe bzw. zum Logout-Ort
    {
      const get = async path => {
        a.chatLog.length = 0
        await cmd(a, `data get entity TestBot Inventory[{id:"minecraft:compass"}].components.${path}`, 700)
        const m = /entity data: (.*)/.exec(a.chatLog.join(' ')); return m ? m[1] : ''
      }
      const compass = async () => {
        const pos = (/\[I; (-?\d+), (-?\d+), (-?\d+)\]/.exec(await get('"minecraft:lodestone_tracker".target.pos')) || []).slice(1).map(Number)
        return { pos, dim: await get('"minecraft:lodestone_tracker".target.dimension'), text: await get('"minecraft:custom_data".PublicBukkitValues."artifactsmp-plugin:tracker_state"') }
      }
      const at = (c, x, z) => Math.abs(c.pos[0] - x) <= 1 && Math.abs(c.pos[2] - z) <= 1
      con('clear TestBot'); con('gamemode survival TestBot')
      a.chatLog.length = 0
      await cmd(a, 'a waffe tracker', 800)
      ok('Waffen-Kompass: ohne Waffe kommt die Hilfe', a.chatLog.some(m => /tracker <(weapon|waffe)>/.test(m)), a.chatLog.join(' | '))
      const v4 = await join('TestBot4')
      con('gamemode creative TestBot4'); con('clear TestBot4'); con('tp TestBot4 60 -60 45'); con('a waffe give bergspalter TestBot4')
      await sleep(2000)
      await cmd(a, 'a waffe tracker bergspalter', 1500)
      let c = await compass()
      ok('Waffen-Kompass: zeigt auf den Traeger, Dimension und Koordinaten in der Beschreibung', at(c, 60, 45) && /overworld/.test(c.dim) && /60 -60 45.*TestBot4 \(online\)/.test(c.text), JSON.stringify(c))
      con('tp TestBot4 20 -60 70'); await sleep(4500)
      c = await compass()
      ok('Waffen-Kompass: wandert mit dem Traeger mit', at(c, 20, 70), JSON.stringify(c))
      con('execute in minecraft:the_nether run tp TestBot4 24 100 40'); await sleep(5000)
      c = await compass()
      ok('Waffen-Kompass: Traeger im Nether', at(c, 24, 40) && /the_nether/.test(c.dim) && /Nether/.test(c.text), JSON.stringify(c))
      con('execute in minecraft:overworld run tp TestBot4 45 -60 25'); await sleep(2500)
      v4.quit(); await sleep(4500)
      c = await compass()
      ok('Waffen-Kompass: Traeger offline, zeigt auf den Logout-Ort', at(c, 45, 25) && /overworld/.test(c.dim) && /(logout spot of|Logout-Ort von) TestBot4/.test(c.text), JSON.stringify(c))
      a.chatLog.length = 0
      await cmd(a, 'a waffe tracker bergspalter', 1200)
      const n = a.inventory.items().filter(i => i.name === 'compass').length
      ok('Waffen-Kompass: kein zweiter fuer dieselbe Waffe', n === 1 && a.chatLog.some(m => /already have a compass|schon einen Kompass/.test(m)), `${n} Kompasse`)
      // ungecraftet und Altar vorhanden: immer der Altar, auch wenn jemand eine Kopie aus /a waffe give traegt
      con('clear TestBot'); con('clear TestBot2'); con('tp TestBot2 70 -60 20'); con('a waffe give chronos_zepter TestBot2'); con('a altar place chronos_zepter 90 -60 65 world 0')
      await sleep(2000)
      await cmd(a, 'a waffe tracker chronos_zepter', 1500)
      c = await compass()
      ok('Waffen-Kompass: ungecraftet, zeigt auf den Altar', at(c, 90, 65) && /90 -60 65.*(not crafted yet|noch nicht gecraftet)/.test(c.text), JSON.stringify(c))
      con('a altar remove chronos_zepter'); await sleep(4500)
      c = await compass()
      ok('Waffen-Kompass: ohne Altar wieder zum Traeger', at(c, 70, 20) && /TestBot2 \(online\)/.test(c.text), JSON.stringify(c))
      con('clear TestBot2')
      con('clear TestBot'); con('kill @e[type=item]'); await sleep(800)
      con('summon item 30 -58 60 {Item:{id:"minecraft:netherite_sword",count:1,components:{"minecraft:custom_data":{PublicBukkitValues:{"artifactsmp-plugin:waffe":"frost_scythe"}}}},PickupDelay:32767,Motion:[0.6d,0.3d,0.0d],Tags:["wurf"]}')
      await sleep(4000)
      a.chatLog.length = 0
      await cmd(a, 'data get entity @e[type=item,tag=wurf,limit=1] Pos', 700)
      const p = /\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]/.exec(a.chatLog.join(' '))
      await cmd(a, 'a waffe tracker frost_scythe', 1500)
      c = await compass()
      ok('Waffen-Kompass: geworfene Waffe dort, wo sie liegen blieb', !!p && Number(p[1]) > 33 && at(c, Math.floor(Number(p[1])), Math.floor(Number(p[3]))), JSON.stringify([p && p.slice(1), c]))
      con('kill @e[type=item]'); await sleep(2500)
      c = await compass()
      ok('Waffen-Kompass: zerstoerte Waffe als verloren markiert', /LOST|VERLOREN/.test(c.text), c.text)
      con('clear TestBot'); await sleep(500)
    }

    // ---------------------------------------------------------------- Zeitstopp: Rueckstoss nur waagerecht
    con('effect clear TestBot3'); con('effect give TestBot3 instant_health 1 10')
    con('item replace entity TestBot3 armor.head with air'); con('item replace entity TestBot3 armor.chest with air')
    con('tp TestBot3 30 -60 30'); con('tp TestBot 34 -60 30'); con('tp TestBot2 31 -60 30')
    con('clear TestBot'); con('a waffe give chronos_zepter TestBot'); con('a cooldown aus TestBot')
    con('clear TestBot2')
    await sleep(2500)
    a.setQuickBarSlot(0)
    a.activateItem(); await sleep(300); a.deactivateItem()
    await sleep(1500)
    const startY = v.entity.position.y
    let maxY = startY
    const track = () => { maxY = Math.max(maxY, v.entity.position.y) }
    v.on('physicsTick', track)
    const tgt = c2.players.TestBot3 && c2.players.TestBot3.entity
    if (tgt) c2.attack(tgt)
    await sleep(3000)
    v.removeListener('physicsTick', track)
    const lg = fs.readFileSync(process.env.SERVER_LOG, 'utf8')
    const zl = lg.split('\n').filter(l => l.includes('[Zeitlupe-Debug]') && l.includes('TestBot3'))
    ok('Zeitstopp: Rueckstoss in der Zeitlupe nur waagerecht', zl.length > 0, zl.length ? zl[zl.length - 1].replace(/^.*\[Zeitlupe-Debug\] /, '') : 'kein Rueckstoss-Ereignis in der Zeitlupe gesehen')
    ok('Zeitstopp: Getroffener fliegt nicht hoch', maxY - startY < 1.3, `hoechster Punkt ${(maxY - startY).toFixed(2)} Bloecke ueber dem Start`)
    {
      // Werte in der Zone: 85 % langsamer, Schwerkraft nur leicht verringert (kein "Fliegen"), Sprungkraft passend dazu
      const attr = async (name) => {
        a.chatLog.length = 0
        await cmd(a, `attribute TestBot3 minecraft:${name} get`, 800)
        const line = a.chatLog.find(m => /TestBot3/.test(m)) || ''
        const m = /(-?\d+(?:\.\d+)?)\s*$/.exec(line.trim()) || /is (-?\d+(?:\.\d+)?)/.exec(line)
        return { v: m ? parseFloat(m[1]) : NaN, line }
      }
      const sp = await attr('movement_speed')
      ok('Zeitstopp: 85 % langsamer', Math.abs(sp.v - 0.1 * 0.15) < 0.002, sp.line)
      const gr = await attr('gravity')
      ok('Zeitstopp: Schwerkraft nur leicht verringert (kein Fliegen)', gr.v >= 0.04 && gr.v <= 0.06, gr.line)
    }
    // ---------------------------------------------------------------- Chronos-Zepter: Zeitkette (3 Spruenge, 3 Herzen durch Ruestung)
    {
      const chainLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Zeitkette-Debug]'))
      const n0 = chainLog().length
      await sleep(6000)   // Zeitlupe vom Zeitstopp-Test vorbei
      con('kill @e[type=!minecraft:player]'); con('effect clear TestBot3'); con('effect clear TestBot2'); con('gamemode survival TestBot2')   // Tiere aus der Welt nicht in der Sichtlinie
      for (const [slot, it] of [['head', 'diamond_helmet'], ['chest', 'diamond_chestplate'], ['legs', 'diamond_leggings'], ['feet', 'diamond_boots']]) {
        con(`item replace entity TestBot3 armor.${slot} with ${it}[enchantments={protection:4}]`)
      }
      con('effect give TestBot3 instant_health 1 10'); con('effect give TestBot2 instant_health 1 10')
      con('effect give TestBot3 resistance 30 1 true')     // Faehigkeiten gehen auch durch Resistenz
      con('tp TestBot3 30 -60 30'); con('tp TestBot2 40 -60 30'); con('tp TestBot 30 -60 40 180 0')
      con('summon husk 35 -60 42 {NoAI:1b,Silent:1b,PersistenceRequired:1b}')
      con('clear TestBot'); con('a waffe give chronos_zepter TestBot'); con('a cooldown aus TestBot')
      await sleep(2500)
      a.setQuickBarSlot(0)
      await a.lookAt(v.entity.position.offset(0, 1.2, 0), true)
      await sleep(200)
      a.swapHands ? a.swapHands() : a._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
      await sleep(400)
      const t2 = a.players.TestBot2 && a.players.TestBot2.entity
      if (t2) await a.lookAt(t2.position.offset(0, 1.2, 0), true)
      await sleep(150)
      a.activateItem(); await sleep(100); a.deactivateItem()
      await sleep(400)
      const husk = Object.values(a.entities).find(e => e.name === 'husk')
      if (husk) await a.lookAt(husk.position.offset(0, 1.2, 0), true)
      await sleep(150)
      a.activateItem(); await sleep(100); a.deactivateItem()
      await sleep(600)
      a.activateItem(); await sleep(100); a.deactivateItem()      // 4. Klick: Kette ist voll, kein weiterer Sprung
      await sleep(1500)
      const lines = chainLog().slice(n0)
      for (const l of lines) results.push('     ' + l.replace(/^.*\[Zeitkette-Debug\] /, ''))
      const s1 = lines.find(l => / Sprung 1\/3 zu TestBot3/.test(l)) || ''
      const m1 = /Leben ([\d.]+) -> ([\d.]+), Abstand ([\d.]+)/.exec(s1)
      ok('Zeitkette: Sprung 1 zum anvisierten Gegner', !!m1 && parseFloat(m1[3]) <= 3.0, s1.replace(/^.*\[Zeitkette-Debug\] /, '') || 'kein Sprung')
      ok('Zeitkette: 2,75 Herzen durch Diamant-Ruestung Schutz IV UND Resistenz II', !!m1 && Math.abs(parseFloat(m1[1]) - parseFloat(m1[2]) - 5.5) < 0.3,
        m1 ? `Leben ${m1[1]} -> ${m1[2]}` : '')
      ok('Zeitkette: Sprung 2 per Rechtsklick zum naechsten Gegner', lines.some(l => / Sprung 2\/3 zu TestBot2/.test(l)), lines.join(' | ').replace(/\[[^\]]*\] /g, ''))
      ok('Zeitkette: Sprung 3', lines.some(l => / Sprung 3\/3 zu /.test(l)), '')
      ok('Zeitkette: hoechstens 3 Spruenge', !lines.some(l => / Sprung 4\//.test(l)), '')
      con('kill @e[type=husk]')
    }
    // ---------------------------------------------------------------- Chronos-Zepter: Zeitfessel (Gegner einfrieren)
    {
      const lockLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Zeitfessel-Debug]'))
      const n0 = lockLog().length
      con('effect clear TestBot3'); con('effect give TestBot3 instant_health 1 10')
      con('tp TestBot3 30 -60 30'); con('tp TestBot 30 -60 38 180 0'); con('tp TestBot2 60 -60 60')
      con('clear TestBot'); con('a waffe give chronos_zepter TestBot'); con('a cooldown aus TestBot')
      await sleep(2500)
      a.setQuickBarSlot(0)
      await a.lookAt(v.entity.position.offset(0, 1.2, 0), true)
      a.setControlState('sneak', true); await sleep(300)
      a.activateItem(); await sleep(150); a.deactivateItem()
      await sleep(300); a.setControlState('sneak', false)
      await sleep(400)
      const p0 = v.entity.position.clone()
      v.setControlState('forward', true); v.setControlState('jump', true)
      await sleep(1500)
      v.setControlState('forward', false); v.setControlState('jump', false)
      await sleep(500)
      const moved = Math.hypot(v.entity.position.x - p0.x, v.entity.position.z - p0.z)
      const ll = lockLog().slice(n0)
      ok('Zeitfessel: anvisierter Gegner eingefroren', ll.some(l => /TestBot fesselt TestBot3 fuer 50 Ticks/.test(l)), ll.map(l => l.replace(/^.*\[Zeitfessel-Debug\] /, '')).join(' | ') || 'kein Zeitfessel-Ereignis')
      ok('Zeitfessel: Gefesselter kommt nicht vom Fleck', moved < 1.0, `${moved.toFixed(2)} Bloecke bewegt`)
      await sleep(1500)
    }
    // ---------------------------------------------------------------- Blutmond-Katana: Blutritual (Schleichen + F), Kosten, Kampf, Fallenlassen
    {
      const bloodLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Blutung-Debug]'))
      const k = await join('TestBot4')
      await sleep(4000)
      con('gamemode survival TestBot4'); con('clear TestBot4'); con('tp TestBot4 20 -60 20')
      con('a waffe give blutmond_katana TestBot4')
      con('give TestBot4 player_head 2'); con('give TestBot4 diamond_block 4')
      await sleep(2000)
      const katSlot = k.inventory.items().find(i => /sword|katana/i.test(i.name))
      if (katSlot) await k.equip(katSlot, 'hand')
      await sleep(400)
      const ritual = async () => {
        k.setControlState('sneak', true); await sleep(300)
        k.swapHands ? k.swapHands() : k._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
        await sleep(300); k.setControlState('sneak', false)
        await sleep(1200)
      }
      let n0 = bloodLog().length
      await ritual()
      let bl = bloodLog().slice(n0)
      ok('Blutritual: fehlende Opfer werden genannt (1 Kopf fehlt)', bl.some(l => /TestBot4 Ritual fuer Stufe 1: es fehlt 1x/.test(l)), bl.map(l => l.replace(/^.*\[Blutung-Debug\] /, '')).join(' | ') || 'kein Ereignis')
      con('give TestBot4 player_head 1')
      await sleep(1000)
      n0 = bloodLog().length
      await ritual()
      bl = bloodLog().slice(n0)
      ok('Blutritual: Stufe 0 -> 1 mit 3 Koepfen und 4 Diamantbloecken', bl.some(l => /TestBot4 Ritual: Stufe 0 -> 1/.test(l)), bl.map(l => l.replace(/^.*\[Blutung-Debug\] /, '')).join(' | ') || 'kein Ereignis')
      const left = k.inventory.items().filter(i => i.name === 'player_head' || i.name === 'diamond_block').map(i => `${i.count}x ${i.name}`)
      ok('Blutritual: Opfer verbraucht', left.length === 0, left.join(', ') || 'nichts mehr da')
      a.chatLog.length = 0
      await cmd(a, 'attribute TestBot4 minecraft:attack_damage get', 1000)
      const dl = a.chatLog.find(m => /TestBot4/.test(m)) || ''
      const dm = /(\d+(?:\.\d+)?)\s*$/.exec(dl.trim())
      ok('Blutung I: +1 Angriffsschaden (8 -> 9)', dm && Math.abs(parseFloat(dm[1]) - 9) < 0.01, dl)
      // im Kampf: Schleichen + F ist kein Ritual
      con('give TestBot4 player_head 3'); con('give TestBot4 diamond_block 6'); con('give TestBot4 netherite_ingot 1')
      con('gamemode survival TestBot3'); con('effect clear TestBot3'); con('tp TestBot3 21 -60 20')
      await sleep(1500)
      const kt = v.players.TestBot4 && v.players.TestBot4.entity
      if (kt) { await v.lookAt(kt.position.offset(0, 1.2, 0), true); v.attack(kt) }
      await sleep(800)
      n0 = bloodLog().length
      await ritual()
      bl = bloodLog().slice(n0)
      ok('Blutritual: im Kampf nicht moeglich', !bl.some(l => /Ritual/.test(l)), bl.map(l => l.replace(/^.*\[Blutung-Debug\] /, '')).join(' | ') || 'kein Ritual (richtig)')
      // Parade: waehrend man pariert, kann man nicht angreifen
      {
        con('a cooldown aus TestBot4'); con('effect clear TestBot3'); con('effect give TestBot3 instant_health 1 10')
        await sleep(1200)
        k.activateItem(); await sleep(150); k.deactivateItem()      // Rechtsklick = Parade
        await sleep(1200)
        const hp0 = v.health
        const kv = k.players.TestBot3 && k.players.TestBot3.entity
        if (kv) { await k.lookAt(kv.position.offset(0, 1.2, 0), true); k.attack(kv) }
        await sleep(1000)
        ok('Parade: man kann waehrend der Parade nicht angreifen', !!kv && v.health >= hp0, `Leben TestBot3 ${hp0} -> ${v.health}`)
        con('a cooldown an TestBot4')
        await sleep(4000)                                            // Parade (5 s) vorbei
      }
      // Fallenlassen: verliert 2 Stufen (I -> 0)
      con('tp TestBot3 30 -60 30')
      n0 = bloodLog().length
      if (k.heldItem) await k.tossStack(k.heldItem)
      await sleep(1500)
      bl = bloodLog().slice(n0)
      ok('Blutmond-Katana fallen gelassen: verliert 2 Stufen (I -> 0)', bl.some(l => /Katana fallen gelassen: Stufe 1 -> 0/.test(l)), bl.map(l => l.replace(/^.*\[Blutung-Debug\] /, '')).join(' | ') || 'kein Ereignis')
      con('kill @e[type=item]')
      // Zwischen-Items (keine Waffen) stapeln bis 16
      con('clear TestBot4'); con('a item give blood_infused_netherite TestBot4 20')
      await sleep(1500)
      const stacks = k.inventory.items().filter(i => /spear/.test(i.name)).map(i => i.count).sort((x, y) => y - x)
      for (const l of fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => /Zwischen-Items|\[Zutaten/.test(l))) results.push('     ' + l)
      ok('Zwischen-Items stapeln bis 16 (20 Stueck = 16 + 4)', stacks.length === 2 && stacks[0] === 16 && stacks[1] === 4, `Stapel: ${stacks.join(', ') || 'keine'}`)
      // Ausloggen im Kampf (TestBot3 hat TestBot4 eben getroffen): zaehlt als Tod durch TestBot3 -> PlayerHeads sieht Killer
      const killLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Kampf-Debug]'))
      const nk = killLog().length
      // /a tracker: Spielerliste (.txt) vor und nach diesem Tod vergleichen
      const tdir = require('path').join(require('path').dirname(process.env.SERVER_LOG), 'plugins', 'ArtifactSMP-plugin', 'tracker')
      const tracker = async (arg = '') => {
        const old = fs.existsSync(tdir) ? fs.readdirSync(tdir) : []
        await cmd(a, 'a tracker' + arg, 2500)
        const f = fs.existsSync(tdir) ? fs.readdirSync(tdir).find(x => !old.includes(x)) : null
        const text = f ? fs.readFileSync(require('path').join(tdir, f), 'utf8') : ''
        const list = [...text.matchAll(/^ *(\d+) +(\S+) +(\d+) +(\d+) +(\d+) h (\d\d) min\r?$/gm)].map(m => ({ name: m[2], kills: +m[3], deaths: +m[4], min: +m[5] * 60 + +m[6] }))
        return { f, text, list, of: n => list.find(r => r.name === n) || {} }
      }
      const t1 = await tracker()
      k.quit()
      await sleep(2000)
      const kl = killLog().slice(nk)
      ok('Ausloggen im Kampf = Tod durch den letzten Gegner (Kopf-Plugin sieht Killer)', kl.some(l => /Tod: TestBot4, Killer: TestBot3/.test(l)) && kl.some(l => /TestBot4 im Kampf ausgeloggt -> Tod durch TestBot3/.test(l)),
        kl.map(l => l.replace(/^.*\[Kampf-Debug\] /, '')).join(' | ') || 'kein Eintrag')
      a.chatLog.length = 0
      const t2 = await tracker(' tode')
      for (const l of t2.text.split(/\r?\n/)) results.push('     ' + l)
      ok('Tracker: .txt mit allen Spielern', /^spieler_.*\.txt$/.test(t2.f || '') && ['TestBot', 'TestBot2', 'TestBot3', 'TestBot4'].every(n => t2.of(n).name), t2.f || 'keine Datei')
      ok('Tracker: Meldung mit Dateiname im Chat', a.chatLog.some(m => t2.f && m.includes('tracker/' + t2.f)), a.chatLog.slice(-1)[0] || '')
      ok('Tracker: Tod gezaehlt (Spieler inzwischen offline)', t2.of('TestBot4').deaths === t1.of('TestBot4').deaths + 1, `${t1.of('TestBot4').deaths} -> ${t2.of('TestBot4').deaths}`)
      ok('Tracker: Kill gezaehlt', t2.of('TestBot3').kills === t1.of('TestBot3').kills + 1, `${t1.of('TestBot3').kills} -> ${t2.of('TestBot3').kills}`)
      ok('Tracker: nach Toden sortiert', t2.list.length > 1 && t2.list.every((r, i) => i === 0 || t2.list[i - 1].deaths >= r.deaths))
      ok('Tracker: Standard nach Kills sortiert', t1.list.length > 1 && t1.list.every((r, i) => i === 0 || t1.list[i - 1].kills >= r.kills))
      con('save-all'); await sleep(2500)
      const t3 = await tracker(' zeit')
      const statFile = require('child_process').execSync(`find "${require('path').dirname(process.env.SERVER_LOG)}" -name "${a.player.uuid}.json" -path "*stats*"`).toString().trim().split('\n')[0]
      const ticks = statFile ? JSON.parse(fs.readFileSync(statFile, 'utf8')).stats['minecraft:custom']['minecraft:play_time'] : -1
      ok('Tracker: Spielzeit stimmt mit der Minecraft-Statistik', ticks > 2400 && Math.abs(t3.of('TestBot').min - Math.floor(ticks / 1200)) <= 1, `${ticks} Ticks = ${t3.of('TestBot').min} min`)
      a.chatLog.length = 0
            const t3n = fs.readdirSync(tdir).length
      c2.chat('/a tracker'); await sleep(2000)
      ok('Tracker: ohne Admin-Rechte gesperrt', fs.readdirSync(tdir).length === t3n)
      // Reset: erst nach confirm (vom selben Admin), Spielzeit bzw. mit "alles" auch Kills und Tode
      const files = () => fs.readdirSync(tdir).filter(x => x.endsWith('.txt')).length
      const nf = files()
      a.chatLog.length = 0
      await cmd(a, 'a tracker confirm', 1500)
      ok('Tracker-Reset: confirm ohne reset macht nichts', files() === nf && !fs.existsSync(tdir + '/reset.yml') && a.chatLog.some(m => /Nothing to confirm|nichts zu best/.test(m)), a.chatLog.slice(-1)[0] || '')
      a.chatLog.length = 0
      await cmd(a, 'a tracker reset', 1000)
      const ask = a.chatLog.slice(-1)[0] || ''
      con('a tracker confirm'); await sleep(1500)
      const r0 = await tracker(' zeit')
      ok('Tracker-Reset: ohne eigenes confirm bleibt alles', /confirm/.test(ask) && !fs.existsSync(tdir + '/reset.yml') && r0.of('TestBot').min >= t3.of('TestBot').min, `${ask} | ${r0.of('TestBot').min} min`)
      const nf2 = files()
      await cmd(a, 'a tracker confirm', 2500)
      ok('Tracker-Reset: alte Liste vorher gesichert', files() === nf2 + 1)
      const r1 = await tracker(' zeit')
      for (const l of r1.text.split(/\r?\n/)) results.push('     ' + l)
      ok('Tracker-Reset: Spielzeit aller Spieler auf 0', r1.list.length >= 4 && r1.list.every(r => r.min === 0) && r0.list.some(r => r.min >= 2), r1.list.map(r => `${r.name} ${r.min}`).join(', '))
      ok('Tracker-Reset: Kills und Tode bleiben', r1.of('TestBot3').kills === t2.of('TestBot3').kills && r1.of('TestBot4').deaths === t2.of('TestBot4').deaths && r1.of('TestBot4').deaths > 0)
      const nf3 = files()
      await cmd(a, 'a tracker confirm', 2000)
      ok('Tracker-Reset: confirm gilt nur einmal', files() === nf3)
      await cmd(a, 'a tracker reset alles', 800); await cmd(a, 'a tracker confirm', 2500)
      const r2 = await tracker()
      ok('Tracker-Reset alles: auch Kills und Tode auf 0', r2.list.length >= 4 && r2.list.every(r => r.kills === 0 && r.deaths === 0 && r.min === 0), r2.list.map(r => `${r.name} ${r.kills}/${r.deaths}/${r.min}`).join(', '))
      con('kill TestBot2'); await sleep(1500)
      const r3 = await tracker(' tode')
      ok('Tracker-Reset: neue Tode zaehlen wieder', r3.of('TestBot2').deaths === 1, `${r3.of('TestBot2').deaths}`)
      con('save-all'); await sleep(2000)
      const ticks2 = JSON.parse(fs.readFileSync(statFile, 'utf8')).stats['minecraft:custom']['minecraft:play_time']
      ok('Tracker-Reset: Minecraft-Statistik bleibt unveraendert', ticks2 > ticks, `${ticks} -> ${ticks2} Ticks`)
    }
    // ---------------------------------------------------------------- gebannte Traenke: Gift / Schaden nicht braubar, aus dem Inventar weg
    {
      const potLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Trank-Debug]'))
      const n0 = potLog().length
      const bottles = pot => [0, 1, 2].map(i => `{Slot:${i}b,id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:${pot}"}}}`).join(',')
      con('tp TestBot 44 -60 44')
      await sleep(1500)
      con(`setblock 40 -60 40 brewing_stand{Fuel:20b,Items:[${bottles('awkward')},{Slot:3b,id:"minecraft:spider_eye",count:1}]}`)
      con(`setblock 42 -60 40 brewing_stand{Fuel:20b,Items:[${bottles('healing')},{Slot:3b,id:"minecraft:fermented_spider_eye",count:1}]}`)
      con(`setblock 44 -60 40 brewing_stand{Fuel:20b,Items:[${bottles('awkward')},{Slot:3b,id:"minecraft:sugar",count:1}]}`)
      await sleep(23000)
      const items = async (x) => {
        a.chatLog.length = 0
        await cmd(a, `data get block ${x} -60 40 Items`, 1000)
        return a.chatLog.join(' ')
      }
      const gift = await items(40), harm = await items(42), sugar = await items(44)
      const pl = potLog().slice(n0)
      ok('Braustand: Gifttrank wird nicht gebraut', /awkward/.test(gift) && !/poison/.test(gift), gift.slice(0, 200))
      ok('Braustand: Schadenstrank wird nicht gebraut', /healing/.test(harm) && !/harming/.test(harm), harm.slice(0, 200))
      ok('Braustand: verhindertes Brauen im Log', pl.filter(l => /Brauen von gebanntem Trank verhindert/.test(l)).length >= 2, pl.map(l => l.replace(/^.*\[Trank-Debug\] /, '')).join(' | ') || 'kein Eintrag')
      ok('Braustand: erlaubte Traenke (Schnelligkeit) gehen weiter', /swiftness/.test(sugar), sugar.slice(0, 200))
      // vorhandene gebannte Traenke verschwinden, erlaubte bleiben
      con('clear TestBot')
      con('give TestBot splash_potion[potion_contents={potion:"minecraft:strong_harming"}] 1')
      con('give TestBot potion[potion_contents={potion:"minecraft:poison"}] 1')
      con('give TestBot potion[potion_contents={potion:"minecraft:strength"}] 1')
      await sleep(4500)
      const pots = a.inventory.items().filter(i => /potion/.test(i.name)).map(i => i.name)
      ok('Gebannte Traenke aus dem Inventar entfernt, erlaubte bleiben', pots.length === 1, pots.join(', ') || 'keine')
      for (const x of [40, 42, 44]) con(`setblock ${x} -60 40 air`)
      con('kill @e[type=item]')
    }
    // ---------------------------------------------------------------- Dorfbewohner verkaufen keine Gift- und Schadenspfeile
    try {
      const count = async (sel) => {
        a.chatLog.length = 0
        await cmd(a, `execute if entity @e[type=villager,${sel}]`, 700)
        const m = a.chatLog.join(' ').match(/Count: (\d+)/i)
        return m ? Number(m[1]) : 0
      }
      const sells = (p) => `nbt={Offers:{Recipes:[{sell:{id:"minecraft:tipped_arrow"${p ? `,components:{"minecraft:potion_contents":{potion:"minecraft:${p}"}}` : ''}}}]}}`
      const BAD = ['poison', 'long_poison', 'strong_poison', 'harming', 'strong_harming']
      con('clear TestBot2'); con('gamemode survival TestBot2'); con('tp TestBot2 36 -60 36')
      for (let i = 0; i < 60; i++) con(`summon villager ${34 + i % 5} -60 38 {Tags:["pfeil"],NoAI:1b,Silent:1b,VillagerData:{profession:"minecraft:fletcher",level:5,type:"minecraft:plains"}}`)   // verteilt, sonst erdruecken sie sich
      await sleep(4000)
      for (const e of Object.values(c2.entities).filter(e => e.name === 'villager')) {      // das Angebot entsteht erst beim Anklicken
        c2.activateEntity(e)
        await sleep(80)
      }
      await sleep(1500)
      if (c2.currentWindow) c2.closeWindow(c2.currentWindow)
      const all = await count('tag=pfeil,' + sells())
      let bad = 0
      for (const p of BAD) bad += await count('tag=pfeil,' + sells(p))
      ok('Pfeilmacher: neue Angebote ohne Gift- und Schadenspfeile', all > 15 && bad === 0, `${all} mit Pfeil-Handel, davon ${bad} verboten`)
      con('kill @e[type=villager,tag=pfeil]')
      await sleep(2500)
      const trade = (p) => `{buy:{id:"minecraft:emerald",count:2},sell:{id:"minecraft:tipped_arrow",count:5,components:{"minecraft:potion_contents":{potion:"minecraft:${p}"}}},maxUses:12}`
      con(`summon villager 36 -60 38 {Tags:["alt"],NoAI:1b,VillagerData:{profession:"minecraft:fletcher",level:5,type:"minecraft:plains"},Offers:{Recipes:[${trade('strong_harming')},${trade('swiftness')},${trade('long_poison')}]}}`)
      await sleep(2000)
      const before = await count('tag=alt,' + sells('strong_harming')) + await count('tag=alt,' + sells('long_poison'))
      const vil = Object.values(c2.entities).find(e => e.name === 'villager')
      if (vil) { await c2.lookAt(vil.position.offset(0, 1, 0), true); c2.activateEntity(vil) }
      await sleep(1500)
      const after = [await count('tag=alt,' + sells('strong_harming')), await count('tag=alt,' + sells('long_poison')), await count('tag=alt,' + sells('swiftness'))]
      if (c2.currentWindow) c2.closeWindow(c2.currentWindow)
      ok('Pfeilmacher: alte Gift- und Schadenspfeile verschwinden, andere bleiben', before === 2 && after.join() === '0,0,1', `vorher ${before}, nachher ${after}`)
    } catch (err) {
      ok('Pfeilmacher', false, 'Fehler: ' + err.message)
    }
    con('kill @e[type=villager,tag=alt]'); con('kill @e[type=item]')

    // ---------------------------------------------------------------- Schmiedetisch: Diamant wird nicht zu Netherit, Vorlagen und Besaetze bleiben
    try {
      con('gamemode survival TestBot2'); con('clear TestBot2'); con('tp TestBot2 36 -60 36'); con('setblock 36 -60 38 smithing_table')
      const V = require('vec3')
      const smith = async (base, template, addition, take) => {
        con('clear TestBot2'); con(`give TestBot2 ${base}`); con(`give TestBot2 ${template}`); con(`give TestBot2 ${addition}`)
        await sleep(1500)
        const win = await c2.openBlock(c2.blockAt(new V(36, -60, 38)))
        for (const [name, slot] of [[template, 0], [base, 1], [addition, 2]]) await c2.moveSlotItem(win.slots.findIndex((it, i) => i >= 4 && it && it.name === name), slot)
        await sleep(1200)
        const out = win.slots[3] ? win.slots[3].name : 'nichts'
        if (take) { await c2.clickWindow(3, 0, 1).catch(() => {}); await sleep(800) }
        c2.closeWindow(win)
        await sleep(1000)                                           // der Server legt die Sachen erst zurueck
        a.chatLog.length = 0                                        // den Server fragen: der Bot verzaehlt sich nach dem Shift-Klick
        await cmd(a, 'data get entity TestBot2 Inventory', 1000)
        return out + ' / ' + [...a.chatLog.filter(m => /entity data/.test(m)).join(' ').matchAll(/\bid: "minecraft:(\w+)"/g)].map(m => m[1]).sort().join(',')
      }
      const T = 'netherite_upgrade_smithing_template', all = b => [b, 'netherite_ingot', T].sort().join(',')
      const up = []
      for (const b of ['diamond_chestplate', 'diamond_sword', 'diamond_horse_armor']) up.push(await smith(b, T, 'netherite_ingot', true) === 'nichts / ' + all(b))
      ok('Schmiedetisch: Diamant wird nicht zu Netherit, Vorlage und Barren bleiben', up.every(x => x), JSON.stringify(up))
      const trim = await smith('netherite_chestplate', 'coast_armor_trim_smithing_template', 'diamond', true)
      ok('Schmiedetisch: Ruestungsbesatz geht weiter', trim === 'netherite_chestplate / netherite_chestplate', trim)
      con('a rules off'); await sleep(1000)
      const free = await smith('diamond_chestplate', T, 'netherite_ingot', true)
      con('a rules on'); await sleep(1000)
      ok('Schmiedetisch: mit /a rules off geht die Aufwertung', free === 'netherite_chestplate / netherite_chestplate', free)
      // Vorlage an der Werkbank kopieren
      con('setblock 36 -60 38 crafting_table'); con('clear TestBot2'); con(`give TestBot2 ${T}`); con('give TestBot2 diamond 7'); con('give TestBot2 netherrack')
      await sleep(1500)
      const table = c2.blockAt(new V(36, -60, 38)), id = c2.registry.itemsByName[T].id
      const copy = c2.recipesFor(id, null, 1, table)
      if (copy.length) await c2.craft(copy[0], 1, table)
      await sleep(1000)
      const have = c2.inventory.items().filter(i => i.name === T).reduce((n, i) => n + i.count, 0)
      ok('Schmiedevorlage laesst sich an der Werkbank kopieren', have === 2, `${have} Vorlagen, ${copy.length} Rezepte`)
    } catch (err) {
      ok('Schmiedetisch', false, 'Fehler: ' + err.message)
    }
    con('setblock 36 -60 38 air'); con('clear TestBot2'); con('a rules on')

    // ---------------------------------------------------------------- /a rules off: keine Beschraenkungen, kein Kampfmodus
    {
      con('a rules off')
      await sleep(1000)
      con('clear TestBot'); con('gamemode survival TestBot'); con('give TestBot iron_sword 1'); con('give TestBot iron_spear 1'); con('give TestBot mace 1')
      con('gamemode survival TestBot3'); con('effect clear TestBot3'); con('effect give TestBot3 instant_health 1 10')
      con('tp TestBot3 50 -60 50'); con('tp TestBot 51 -60 50')
      await sleep(1500)
      a.setQuickBarSlot(0)
      await sleep(1200)                                  // volle Schlagkraft
      a.chatLog.length = 0
      const hp0 = v.health
      let hpMin = hp0
      const onHp = () => { hpMin = Math.min(hpMin, v.health) }
      v.on('health', onHp)
      const t3 = a.players.TestBot3 && a.players.TestBot3.entity
      if (t3) { await a.lookAt(t3.position.offset(0, 1.2, 0), true); a.attack(t3) }
      await sleep(3500)
      v.removeListener('health', onHp)
      const names = a.inventory.items().map(i => i.name)
      ok('Regeln aus: Speer und Streitkolben ohne Nummer bleiben', names.includes('iron_spear') && names.includes('mace'), names.join(', ') || 'leer')
      ok('Regeln aus: Treffer trotzdem, aber kein Kampfmodus', hpMin < hp0 && !a.chatLog.some(m => /in combat|im Kampf/i.test(m)), `Leben ${hp0} -> ${hpMin}; ` + (a.chatLog.filter(m => /kampf|combat/i.test(m)).join(' | ') || 'kein Kampf-Hinweis'))
      con('a rules on')
      await sleep(4000)
      const names2 = a.inventory.items().map(i => i.name)
      ok('Regeln wieder an: Speer und Streitkolben ohne Nummer entfernt', !names2.includes('iron_spear') && !names2.includes('mace'), names2.join(', ') || 'leer')
      con('clear TestBot')
    }
    // ---------------------------------------------------------------- Apostel (Plugin Artifact-Apostel): fuer sie gelten die Regeln nicht
    {
      const vec = require('vec3')
      const giveAll = who => {
        con(`clear ${who}`); con(`give ${who} enchanted_golden_apple 64`); con(`give ${who} end_crystal 64`); con(`give ${who} netherite_spear[enchantments={lunge:3}]`)
        con(`give ${who} splash_potion[potion_contents={potion:"minecraft:strong_harming"}]`); con(`give ${who} mace[enchantments={density:5}]`)
      }
      const count = bot => { const o = {}; for (const i of bot.inventory.items()) o[i.name] = (o[i.name] || 0) + i.count; return o }
      con('apostelstub TestBot2 an')
      for (const n of ['TestBot', 'TestBot2', 'TestBot3']) { con(`gamemode survival ${n}`); con(`effect clear ${n}`) }
      con('tp TestBot 60 -60 60'); con('tp TestBot2 36 -60 36'); con('tp TestBot3 60 -60 30')
      con('setblock 38 -60 34 brewing_stand{Fuel:20b,Items:[{Slot:0b,id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:awkward"}}},{Slot:3b,id:"minecraft:spider_eye",count:1}]}')
      const brewStart = Date.now()
      giveAll('TestBot2'); giveAll('TestBot')
      await sleep(5000)
      const ap = count(c2), no = count(a)
      ok('Apostel: OP-Gaps, Kristalle, Speer, Schadenstrank und Mace ohne Nummer bleiben', ap.enchanted_golden_apple === 64 && ap.end_crystal === 64 && ap.netherite_spear === 1 && ap.splash_potion === 1 && ap.mace === 1, JSON.stringify(ap))
      ok('Apostel: fuer andere Spieler gelten die Regeln weiter', no.enchanted_golden_apple === 4 && no.end_crystal === 8 && !no.netherite_spear && !no.splash_potion && !no.mace, JSON.stringify(no))
      con('clear TestBot'); con('kill @e[type=item]')
      try {
        con('clear TestBot2'); con('setblock 36 -60 38 anvil[facing=north]'); con('give TestBot2 mace'); con('give TestBot2 enchanted_book[stored_enchantments={density:3}]'); con('experience add TestBot2 100 levels')
        await sleep(2000)
        const win = await c2.openBlock(c2.blockAt(new vec(36, -60, 38)))
        const slotOf = name => win.slots.findIndex((it, i) => i >= 3 && it && it.name === name)
        await c2.moveSlotItem(slotOf('mace'), 0); await c2.moveSlotItem(slotOf('enchanted_book'), 1); await sleep(1500)
        ok('Apostel: darf Streitkolben am Amboss verzaubern', !!win.slots[2] && win.slots[2].name === 'mace', win.slots[2] ? win.slots[2].name : 'kein Ergebnis')
        c2.closeWindow(win)
        con('setblock 36 -60 38 crafting_table'); con('clear TestBot2'); con('give TestBot2 heavy_core 2'); con('give TestBot2 breeze_rod 2')
        await sleep(1500)
        const w2 = await c2.openBlock(c2.blockAt(new vec(36, -60, 38)))
        const from = name => w2.slots.findIndex((it, i) => i >= 10 && it && it.name === name)
        await c2.moveSlotItem(from('heavy_core'), 2); await c2.moveSlotItem(from('breeze_rod'), 5); await sleep(1000)
        const n0 = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('TestBot2 craftet Streitkolben').length
        await c2.clickWindow(0, 0, 1); await sleep(1000); c2.closeWindow(w2); await sleep(2500)
        const n1 = fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('TestBot2 craftet Streitkolben').length
        ok('Apostel: craftet Streitkolben ohne Limit, zaehlt nicht mit', (count(c2).mace || 0) >= 1 && n0 === n1, JSON.stringify(count(c2)))
      } catch (err) {
        ok('Apostel: Amboss und Werkbank', false, 'Fehler: ' + err.message)
      }
      con('setblock 36 -60 38 air')
      // zwei Smash-Treffer direkt nacheinander: keine Abklingzeit, kein Kampfmodus fuer den Apostel
      for (const [slot, it] of [['head', 'diamond_helmet'], ['chest', 'diamond_chestplate'], ['legs', 'diamond_leggings'], ['feet', 'diamond_boots']]) con(`item replace entity TestBot3 armor.${slot} with ${it}[enchantments={protection:4}]`)
      con('clear TestBot2'); con('give TestBot2 mace'); con('effect give TestBot2 resistance 60 4 true')
      c2.setQuickBarSlot(0)
      const blocked = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('Abklingzeit: Treffer von TestBot2').length
      const b0 = blocked()
      c2.chatLog.length = 0; v.chatLog.length = 0
      const dealt = []
      for (let n = 0; n < 2; n++) {
        con('tp TestBot3 30 -60 30'); con('effect give TestBot3 instant_health 1 10'); await sleep(1500)
        const before = v.health; let low = before
        const onH = () => { low = Math.min(low, v.health) }
        v.on('health', onH)
        con('tp TestBot2 31 -52 30'); await sleep(300)
        await new Promise(done => {
          const t0 = Date.now()
          const tick = () => {
            const t = c2.players.TestBot3 && c2.players.TestBot3.entity
            const hit = t && c2.entity.velocity.y < 0 && c2.entity.position.y + 60 < 1.2
            if (hit) c2.attack(t)
            if (hit || Date.now() - t0 > 5000) { c2.removeListener('physicsTick', tick); done() }
          }
          c2.on('physicsTick', tick)
        })
        await sleep(1200); v.removeListener('health', onH); dealt.push(before - low)
      }
      ok('Apostel: keine Mace-Abklingzeit, zwei Smash-Treffer nacheinander', dealt[0] > 2 && dealt[1] > 2 && blocked() === b0, dealt.map(d => d.toFixed(1)).join(' / ') + ' Schaden')
      const fight = l => l.some(m => /You are now in combat|Du bist jetzt im Kampf|in combat|im Kampf/i.test(m))
      ok('Apostel: selbst nie im Kampf, der Gegner schon', !fight(c2.chatLog) && fight(v.chatLog), `Apostel: ${c2.chatLog.filter(m => /kampf|combat/i.test(m)).join(' | ') || '-'}; Gegner: ${v.chatLog.filter(m => /kampf|combat/i.test(m)).join(' | ') || '-'}`)
      await sleep(Math.max(0, 23000 - (Date.now() - brewStart)))
      a.chatLog.length = 0; await cmd(a, 'data get block 38 -60 34 Items', 1000)
      ok('Apostel: darf gebannte Traenke brauen', /poison/.test(a.chatLog.join(' ')), a.chatLog.join(' ').slice(0, 200))
      con('setblock 38 -60 34 air')
      // Apostel tot: Gegner sofort aus dem Kampf. Abgesetzt: die Regeln gelten sofort wieder
      if (c2.entity) { con('effect clear TestBot2'); con('tp TestBot2 31 -60 30'); con('effect give TestBot3 instant_health 1 10'); await sleep(800); const t = c2.players.TestBot3 && c2.players.TestBot3.entity; if (t) c2.attack(t); await sleep(600) }
      v.chatLog.length = 0; con('kill TestBot2'); await sleep(2500)
      ok('Apostel tot: der Gegner ist sofort aus dem Kampf', v.chatLog.some(m => /no longer in combat|nicht mehr im Kampf/i.test(m)), v.chatLog.join(' | '))
      giveAll('TestBot2'); await sleep(3000); con('apostelstub TestBot2 aus'); await sleep(5000)
      const ex = count(c2)
      ok('Apostel abgesetzt: die Regeln gelten wieder', ex.enchanted_golden_apple === 4 && ex.end_crystal === 8 && !ex.netherite_spear && !ex.splash_potion && !ex.mace, JSON.stringify(ex))
      con('clear TestBot2'); con('kill @e[type=item]'); await sleep(500)       // TestBot3 behaelt die Ruestung fuer die naechsten Tests
    }
    // ---------------------------------------------------------------- Shadow Blade: Markierung
    con('kill @e[type=slime]')
    const shadowLog = () => fs.readFileSync(process.env.SERVER_LOG, 'utf8').split('\n').filter(l => l.includes('[Shadow-Debug]'))
    con('effect clear TestBot3'); con('effect give TestBot3 instant_health 1 10'); con('gamemode survival TestBot3')
    con('tp TestBot3 30 -60 30'); con('tp TestBot 30 -60 36 180 0'); con('tp TestBot2 31 -60 30')
    con('clear TestBot'); con('a waffe give shadow_blade TestBot'); con('a cooldown aus TestBot')
    await sleep(3500)   // Zeitlupe vorbei
    a.setQuickBarSlot(0)
    await a.lookAt(v.entity.position.offset(0, 1.2, 0), true)
    a.activateItem(); await sleep(200); a.deactivateItem()
    await sleep(2500)
    ok('Shadow: Dagger Slash markiert Spieler', shadowLog().some(l => l.includes('TestBot markiert TestBot3')), shadowLog().slice(-1)[0] || 'keine Markierung')
    const n0 = shadowLog().length
    const tgt2 = c2.players.TestBot3 && c2.players.TestBot3.entity
    if (tgt2) c2.attack(tgt2)
    await sleep(1500)
    const bonusLine = shadowLog().slice(n0).find(l => l.includes('ist markiert'))
    ok('Shadow: Markierter nimmt +10 % Schaden', !!bonusLine && (() => { const m = /Schaden ([\d.]+) -> ([\d.]+)/.exec(bonusLine); return m && Math.abs(parseFloat(m[2]) / parseFloat(m[1]) - 1.1) < 0.01 })(), bonusLine || 'kein Mehrschaden')
    // Teleport (F) verbraucht die Markierung
    a.swapHands ? a.swapHands() : a._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    await sleep(1500)
    ok('Shadow: Teleport verbraucht die Markierung', shadowLog().some(l => l.includes('durch Teleport verbraucht')), shadowLog().slice(-1)[0] || '')
    // normaler Treffer markiert nicht
    const n1 = shadowLog().length
    const tgt3 = a.players.TestBot3 && a.players.TestBot3.entity
    if (tgt3) { await a.lookAt(tgt3.position.offset(0, 1.2, 0), true); a.attack(tgt3) }
    await sleep(1000)
    ok('Shadow: normaler Treffer markiert nicht', !shadowLog().slice(n1).some(l => l.includes('markiert TestBot3')))
    // Tod entfernt die Markierung
    con('tp TestBot 30 -60 36 180 0')
    await sleep(1500)
    await a.lookAt(v.entity.position.offset(0, 1.2, 0), true)
    a.activateItem(); await sleep(200); a.deactivateItem()
    await sleep(2500)
    con('kill TestBot3')
    await sleep(1500)
    ok('Shadow: Tod entfernt die Markierung', shadowLog().some(l => l.includes('Markierung auf TestBot3 durch Tod entfernt')), shadowLog().slice(-1)[0] || '')
    v.quit(); c2.quit()
  }

  // ---------------------------------------------------------------- Eisschloss-Schematic (WorldEdit) einfuegen und Bloecke pruefen
  const weDir = require('path').join(__dirname, 'server', 'plugins', 'WorldEdit.jar')
  if (fs.existsSync(weDir)) {
    const probes = JSON.parse(fs.readFileSync(require('path').join(__dirname, 'eisschloss-proben.json'), 'utf8'))
    await cmd(a, 'gamemode creative', 800)
    await cmd(a, 'setblock 200 -51 200 barrier', 500)
    await cmd(a, 'tp TestBot 200.5 -50 200.5 0 0', 4000)
    a.chatLog.length = 0
    await cmd(a, '/schem list', 2000)
    console.log('WE list: ' + a.chatLog.slice(-4).join(' | '))
    await cmd(a, '/schem load Frost-Eisschloss.schem', 2500)
    const pastePos = a.entity.position.floored()
    console.log('Paste bei ' + pastePos)
    await cmd(a, '/paste', 5000)
    await cmd(a, 'tp TestBot 200 -30 230 180 20', 4000)
    let good = 0, bad = []
    const o = pastePos
    let skipped = 0
    for (const [dx, dy, dz, b] of probes) {
      if (o.y + dy < -64) { skipped++; continue }   // unter dem Weltboden des Testwelt
      const bl = a.blockAt(new (require('vec3'))(o.x + dx, o.y + dy, o.z + dz))
      const name = bl ? bl.name : '?'
      if (name === b || (b === 'air' && (name === 'air' || name === 'cave_air'))) good++
      else bad.push(`${dx},${dy},${dz}: ${name} statt ${b}`)
    }
    ok('Eisschloss: Schematic laesst sich laden und einfuegen', a.chatLog.some(m => /loaded|geladen|pasted|eingef/i.test(m)), a.chatLog.slice(-3).join(' | '))
    ok('Eisschloss: Bloecke stimmen', good >= probes.length - skipped - 2 && good > 150, `${good}/${probes.length - skipped} stimmen (Paste bei ${o})` + (bad.length ? '; z.B. ' + bad.slice(0, 3).join('; ') : ''))
  }

  // ---------------------------------------------------------------- Meteor-Krater verschwindet nach 30 s wieder
  if (process.env.CONSOLE) {
    const V3 = require('vec3')
    con('gamemode creative TestBot'); con('clear TestBot'); con('a waffe give dragons_crossbow TestBot'); con('a cooldown aus TestBot')
    con('tp TestBot 100.5 -60 100.5 -90 20')
    con('gamemode survival TestBot3'); con('effect clear TestBot3'); con('clear TestBot3'); con('tp TestBot3 107.5 -60 100.5'); con('effect give TestBot3 instant_health 1 10')
    await sleep(4000)
    const box = () => {
      const out = []
      for (let x = 96; x <= 124; x++) for (let z = 92; z <= 108; z++) for (let y = -63; y <= -57; y++) {
        const bl = a.blockAt(new V3(x, y, z)); out.push(bl ? bl.name : '?')
      }
      return out
    }
    const before = box()
    const cb = a.inventory.items().find(i => i.name === 'crossbow')
    if (cb) await a.equip(cb, 'hand')
    await a.lookAt(new V3(107, -61, 100.5), true)
    await sleep(300)
    a._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    await sleep(700)
    // Hoellenfeuer: wer brennend stirbt, brennt nach dem Respawn nicht weiter (Feuer-Flag, wie es der Client sieht)
    const onFire = () => { const vv = global.__v; const m = vv && vv.entity && vv.entity.metadata && vv.entity.metadata[0]; return typeof m === 'number' ? (m & 1) === 1 : null }
    const fireBefore = onFire()
    con('kill TestBot3')
    await sleep(2300)
    const during = box()
    const lava = during.filter(n => ['magma_block', 'netherrack', 'obsidian', 'lava'].includes(n)).length
    ok('Meteor: Krater entsteht', lava > 5, `${lava} Kraterbloecke`)
    await sleep(3500)
    {
      const sl = fs.readFileSync(process.env.SERVER_LOG, 'utf8')
      const burned = fireBefore, still = onFire()
      const stopped = /\[Hoellenfeuer-Debug\] TestBot3 gestorben - Brennen beendet/.test(sl)
      for (const l of sl.split('\n').filter(l => /Hoellenfeuer|TestBot3 (died|was|burned|went)|HOELLENFEUER/.test(l)).slice(-8)) results.push('     ' + l.slice(0, 200))
      const relit = /\[Hoellenfeuer-Debug\] TestBot3 nach Respawn noch brennend/.test(sl)
      const alive = global.__v && global.__v.health > 0
      ok('Hoellenfeuer: gestorben -> Brennen beendet, nach dem Respawn kein Feuer', stopped && alive && still === false && !relit,
        `vor dem Tod Feuer-Flag: ${burned}, beim Tod beendet: ${stopped}, wieder da: ${alive}, nach Respawn Feuer-Flag: ${still}, musste nachloeschen: ${relit}`)
    }
    await sleep(31000)
    const afterB = box()
    const diff = afterB.filter((n, i) => n !== before[i]).length
    ok('Meteor: Krater nach 30 s wieder weg (Boden wie vorher)', lava > 5 && diff === 0, `${diff} Bloecke anders als vorher`)
    con('a cooldown an TestBot')

    // ---------------------------------------------------------------- Endkristalle: hoechstens 8 im Inventar, 5 s Abklingzeit
    con('gamemode survival TestBot'); con('clear TestBot'); con('effect give TestBot resistance 60 4 true')
    con('tp TestBot 140.5 -60 140.5')
    con('give TestBot end_crystal 20')
    await sleep(3500)
    const cryst = () => a.inventory.items().filter(i => i.name === 'end_crystal').reduce((n, i) => n + i.count, 0)
    ok('Endkristalle: hoechstens 8 im Inventar', cryst() === 8, `${cryst()} im Inventar`)
    con('setblock 143 -61 140 minecraft:bedrock'); con('setblock 140 -61 143 minecraft:bedrock'); con('setblock 137 -61 140 minecraft:bedrock')
    con('setblock 140 -61 137 minecraft:obsidian')
    await sleep(1500)
    const ec = a.inventory.items().find(i => i.name === 'end_crystal')
    if (ec) await a.equip(ec, 'hand')
    const place = async (x, z) => {
      try { await a.activateBlock(a.blockAt(new V3(x, -61, z)), new V3(0, 1, 0)) } catch (e) { console.log('activateBlock: ' + e.message) }
      await sleep(600)
    }
    const crystals = () => Object.values(a.entities).filter(e => e.name === 'end_crystal' && e.position.distanceTo(a.entity.position) < 8).length
    await place(140, 137)
    ok('Endkristalle: auf Obsidian nicht mehr setzbar', crystals() === 0, `${crystals()} Kristalle`)
    await sleep(5200)
    await place(143, 140)
    const c1 = crystals()
    await place(140, 143)
    const c2 = crystals()
    ok('Endkristalle: zweiter Kristall direkt danach blockiert', c1 === 1 && c2 === 1, `nach 1.: ${c1}, nach 2.: ${c2}`)
    await sleep(5200)
    await place(137, 140)
    const c3 = crystals()
    ok('Endkristalle: nach 5 s wieder setzbar', c3 === 2, `${c3}`)
    con('tp @e[type=minecraft:end_crystal] 0 -300 0'); con('clear TestBot')
    // OP-Gapples: hoechstens 4 im Inventar
    con('give TestBot enchanted_golden_apple 10')
    await sleep(3500)
    const opg = () => a.inventory.items().filter(i => i.name === 'enchanted_golden_apple').reduce((n, i) => n + i.count, 0)
    ok('OP-Gapples: hoechstens 4 im Inventar', opg() === 4, `${opg()} im Inventar`)
    const dropped = Object.values(a.entities).filter(e => e.name === 'item' && e.position.distanceTo(a.entity.position) < 4).length
    ok('OP-Gapples: Ueberzaehlige fallen auf den Boden', dropped >= 1, `${dropped} Items am Boden`)
    await sleep(3500)
    ok('OP-Gapples: Ueberzaehlige werden nicht wieder aufgehoben', opg() === 4, `${opg()} im Inventar`)
    con('kill @e[type=minecraft:item]'); con('give TestBot golden_apple 20')
    await sleep(2500)
    const gold = () => a.inventory.items().filter(i => i.name === 'golden_apple').reduce((n, i) => n + i.count, 0)
    ok('OP-Gapples: normale Goldaepfel ohne Limit', gold() === 20, `${gold()} normale Goldaepfel`)
    con('clear TestBot'); con('gamemode creative TestBot')
    await sleep(1000)
  }

  // ---------------------------------------------------------------- Strukturen-Plugin: planen, alle 8 bauen, Goldblock + Himmel pruefen
  const plugDir = require('path').join(__dirname, 'server', 'plugins')
  if (true) {   // Strukturen sind Teil von ArtifactSMP
    await cmd(a, 'gamemode creative', 800)
    a.chatLog.length = 0
    // Flache Testwelt hat nur Ebene -> Strukturen von Hand platzieren (bauen wird getestet), Biom-Regeln separat
    const spots = { frost_scythe: [800, 800], dragons_crossbow: [-800, 800], poseidons_trident: [800, -800], shadow_blade: [-800, -800],
      blood_moon_katana: [1300, 0], thunder_hammer: [-1300, 0], chronos_zepter: [0, 1300], bergspalter: [0, -1300] }
    for (const [id, [x, z]] of Object.entries(spots)) await cmd(a, `astructure place ${id} ${x} ${z}`, 600)
    ok('Strukturen: 8 von Hand platziert', a.chatLog.filter(m => / wird bei .* gebaut/.test(m)).length === 8, a.chatLog.slice(-2).join(' | '))
    let done = false
    let last = ''
    const t0 = Date.now()
    while (Date.now() - t0 < 12 * 60 * 1000) {
      a.chatLog.length = 0
      await cmd(a, 'astructure status', 2500)
      last = a.chatLog.join(' | ')
      if (/Nichts im Bau/.test(last)) { done = true; break }
      await sleep(7000)
    }
    ok('Strukturen: alle gebaut', done && /Fertig: 8\/8/.test(last), last + ` (${Math.round((Date.now() - t0) / 1000)} s)`)
    a.chatLog.length = 0
    await cmd(a, 'astructure check', 3000)
    const lines = a.chatLog.filter(m => m.startsWith('CHECK'))
    for (const id of ['frost_scythe', 'dragons_crossbow', 'poseidons_trident', 'shadow_blade', 'blood_moon_katana', 'thunder_hammer', 'chronos_zepter', 'bergspalter']) {
      const l = lines.find(m => m.startsWith('CHECK ' + id + ' ')) || ''
      ok(`Struktur ${id}: Goldblock da, freier Himmel`, /gold=true sky=true area=(true|manual)/.test(l), l)
    }
    const sb = lines.find(m => m.startsWith('CHECK shadow_blade ')) || ''
    const lm = sb.match(/loot=(\d+)\/(\d+)/)
    ok('Uralte Stadt: alle Beutetruhen mit Vanilla-Beutetabelle', !!lm && lm[1] === lm[2] && Number(lm[2]) >= 20, sb)
    const om = sb.match(/op=(\d+)\/(\d+)/)
    ok('Uralte Stadt: genau 4 Truhen mit je 2 OP-Gapples', !!om && om[1] === '8' && om[2] === '4', sb)
    {
      // Beute neu auswuerfeln: wieder genau 4 Truhen mit je 2 OP-Gapples
      a.chatLog.length = 0
      await cmd(a, 'astructure reroll shadow_blade', 4000)
      const rr = a.chatLog.find(m => /Beute in \d+ Truhen neu/.test(m)) || ''
      await cmd(a, 'astructure check shadow_blade', 3000)
      const sb2 = a.chatLog.find(m => m.startsWith('CHECK shadow_blade ')) || ''
      const om2 = sb2.match(/op=(\d+)\/(\d+)/)
      ok('Uralte Stadt: /astructure reroll wuerfelt die Beute neu (wieder 4 x 2 OP-Gapples)', rr !== '' && !!om2 && om2[1] === '8' && om2[2] === '4', rr + ' | ' + sb2)
    }
    for (const id of ['bergspalter', 'frost_scythe', 'dragons_crossbow', 'poseidons_trident', 'blood_moon_katana', 'thunder_hammer', 'chronos_zepter']) {
      const bs = lines.find(m => m.startsWith('CHECK ' + id + ' ')) || ''
      const bm = bs.match(/loot=(\d+)\/(\d+)/)
      ok(`Truhen ${id}: alle mit Beutepool gefuellt (mind. 4)`, !!bm && bm[1] === bm[2] && Number(bm[2]) >= 4, bs)
    }
    // Schutz um den Goldblock: Bot (Op, aber ohne bypass) darf nichts abbauen/setzen
    {
      const l = lines.find(m => m.startsWith('CHECK thunder_hammer ')) || ''
      const mm = l.match(/at (-?\d+) (-?\d+) (-?\d+)/)
      if (mm) {
        const V3 = require('vec3')
        const [gx, gy, gz] = [Number(mm[1]), Number(mm[2]), Number(mm[3])]
        await cmd(a, 'gamemode creative', 600)
        await cmd(a, `tp TestBot ${gx + 2.5} ${gy + 1} ${gz + 0.5}`, 4000)
        const target = a.blockAt(new V3(gx, gy, gz))
        try { await a.dig(target, true) } catch (e) { console.log('dig: ' + e.message) }
        await sleep(1500)
        const after = a.blockAt(new V3(gx, gy, gz))
        // Server fragen (die Client-Ansicht kann kurz nach dem Abbauversuch noch Luft zeigen)
        a.chatLog.length = 0
        await cmd(a, `execute if block ${gx} ${gy} ${gz} minecraft:gold_block run say GOLDCHECK_OK`, 1500)
        const srv = a.chatLog.some(m => m.includes('GOLDCHECK_OK'))
        ok('Schutz: Goldblock laesst sich nicht abbauen', srv, 'Server: ' + (srv ? 'gold_block' : 'weg') + ', Client: ' + (after && after.name))
        await cmd(a, 'give TestBot cobblestone 4', 800)
        try {
          await a.equip(a.inventory.items().find(i => i.name === 'cobblestone'), 'hand')
          await a.placeBlock(a.blockAt(new V3(gx, gy, gz)), new V3(0, 1, 0))
        } catch (e) { console.log('place: ' + e.message) }
        await sleep(1500)
        const above = a.blockAt(new V3(gx, gy + 1, gz))
        ok('Schutz: auf dem Goldblock laesst sich nichts setzen', above && above.name.endsWith('air'), above && above.name)
      } else ok('Schutz: Goldblock laesst sich nicht abbauen', false, 'keine Koordinaten')
    }
    // Bot oeffnet eine Beutetruhe und schaut, ob Beute drin ist
    const cm = sb.match(/chest (-?\d+) (-?\d+) (-?\d+)/)
    if (cm) {
      const V3 = require('vec3')
      const [cx, cy, cz] = [Number(cm[1]), Number(cm[2]), Number(cm[3])]
      await cmd(a, 'gamemode survival', 600)
      await cmd(a, `tp TestBot ${cx + 0.5} ${cy} ${cz + 1.5}`, 5000)
      let items = []
      try {
        const win = await a.openContainer(a.blockAt(new V3(cx, cy, cz)))
        await sleep(800)
        items = win.containerItems().map(i => `${i.count}x ${i.name}`)
        win.close()
      } catch (e) { items = ['Fehler: ' + e.message] }
      ok('Uralte Stadt: Truhe enthaelt Beute', items.length > 0 && !items[0].startsWith('Fehler'), items.slice(0, 12).join(', '))
      await cmd(a, 'gamemode creative', 600)
    } else ok('Uralte Stadt: Truhe enthaelt Beute', false, 'keine Truhen-Koordinaten')
    // ---------------------------------------------------------------- /a struktur rotate: Tempel drehen, Bloecke unabhaengig aus der Bauplan-Datei nachrechnen
    {
      const P = require('path')
      const id = 'thunder_hammer'
      const res = P.join(__dirname, '..', '..', 'src', 'main', 'resources', 'structures')
      const plan = JSON.parse(fs.readFileSync(P.join(res, 'structures.json'), 'utf8'))[id]
      const buf = require('zlib').gunzipSync(fs.readFileSync(P.join(res, plan.pieces[0].file)))
      const [W, H, L, N] = [5, 9, 13, 17].map(o => buf.readInt32BE(o))
      let o = 21
      const names = []
      for (let i = 0; i < N; i++) { const n = buf.readUInt16BE(o); names.push(buf.toString('utf8', o + 2, o + 2 + n)); o += 2 + n }
      const DIR = ['north', 'east', 'south', 'west']
      const turnPos = (x, z, t) => { let w = W, l = L; for (let i = 0; i < t; i++) { [x, z] = [l - 1 - z, x]; [w, l] = [l, w] } return [x, z] }
      const turnName = (n, t) => {
        const m = n.match(/^([^[]+)\[(.*)\]$/)
        if (!m) return n
        const out = m[2].split(',').map(kv => {
          let [k, v] = kv.split('=')
          if (DIR.includes(k)) k = DIR[(DIR.indexOf(k) + t) % 4]
          if (k === 'facing' && DIR.includes(v)) v = DIR[(DIR.indexOf(v) + t) % 4]
          if (k === 'axis' && t % 2 && v !== 'y') v = v === 'x' ? 'z' : 'x'
          if (k === 'rotation') v = (Number(v) + 4 * t) % 16
          return `${k}=${v}`
        })
        return `${m[1]}[${out.join(',')}]`
      }
      // Stichprobe: nur Bloecke mit Richtung (Treppen, Saeulen ...), gleichmaessig verteilt
      const dirs = []
      for (let i = 0; i < W * H * L; i++) {
        const n = names[buf.readUInt16LE(o + 2 * i)]
        if (/stairs\[|axis=[xz]|_wall\[|fence\[|facing=(north|east|south|west)/.test(n) && !/#|chest|leaves/.test(n)) dirs.push(i)
      }
      const pick = Array.from({ length: 80 }, (_, k) => dirs[Math.floor((k + 0.5) * dirs.length / 80)])
      const site = () => { const y = fs.readFileSync(P.join(plugDir, 'ArtifactSMP-plugin', 'structures', 'sites.yml'), 'utf8'); const m = y.match(new RegExp(`  ${id}:\\n((?:    .*\\n)+)`)); return m ? m[1] : '' }
      const y0 = Number((site().match(/ y0: (-?\d+)/) || [])[1])
      const ox = -1300 - Math.floor(W / 2), oz = -Math.floor(L / 2)
      con(`forceload add ${ox} ${oz} ${ox + W} ${oz + L}`); await sleep(3000)
      let tag = 0
      const check = async (t) => {
        const T = `ROT${++tag}_`
        for (const i of pick) {
          const y = Math.floor(i / (W * L)), r = i - y * W * L
          const [x, z] = turnPos(r % W, Math.floor(r / W), t)
          con(`execute if block ${ox + x} ${y0 + y} ${oz + z} ${turnName(names[buf.readUInt16LE(o + 2 * i)], t)} run say ${T}${i}`)
        }
        await sleep(4000)
        return new Set([...fs.readFileSync(process.env.SERVER_LOG, 'utf8').matchAll(new RegExp(T + '\\d+', 'g'))].map(m => m[0])).size
      }
      const lootPos = (k, t) => { const [lx, ly, lz] = plan.loot[k]; const [x, z] = turnPos(lx, lz, t); return `${ox + x} ${y0 + ly} ${oz + z}` }
      const ask = async (c) => { a.chatLog.length = 0; await cmd(a, c, 1500); return a.chatLog.join(' | ') }
      const waitDone = async () => {
        const t1 = Date.now()
        while (Date.now() - t1 < 6 * 60 * 1000) { await sleep(5000); if (/Nichts im Bau/.test(await ask('astructure status'))) return Math.round((Date.now() - t1) / 1000) }
        return -1
      }
      const gold0 = (lines.find(m => m.startsWith('CHECK ' + id + ' ')) || '').match(/at (-?\d+) (-?\d+) (-?\d+)/).slice(1).map(Number)
      const n0 = await check(0)
      ok('Drehen: Messung vorher stimmt mit dem Bauplan', n0 >= 78, `${n0}/80 Bloecke`)
      con(`a altar place donnerhammer ${gold0[0]} ${gold0[1] + 1} ${gold0[2]}`)
      con(`item replace block ${lootPos(0, 0)} container.0 with diamond_block 7`)
      con(`data modify block ${lootPos(1, 0)} Items set value []`)
      await sleep(1500)
      const r45 = await ask(`a struktur rotate ${id} 45`)
      ok('Drehen: nur 90-Grad-Schritte', /90-Grad-Schritten/.test(r45) && !/rotation|rotate_to/.test(site()), r45)
      // zwei Befehle direkt hintereinander: auf der flachen Welt ist das Drehen sonst schon fertig, bevor der zweite kommt
      a.chatLog.length = 0
      a.chat(`/a struktur rotate ${id} 90`)
      const again = await (async () => { a.chat(`/a struktur rotate ${id} 90`); await sleep(1500); return a.chatLog.join(' | ') })()
      ok('Drehen: startet', /wird um 90 Grad im Uhrzeigersinn gedreht/.test(again), again)
      ok('Drehen: waehrenddessen nicht noch einmal', /bitte warten/.test(again), again)
      const s90 = await waitDone()
      const n1 = await check(1), wrong = await check(0)
      ok('Drehen 90: Bloecke stehen gedreht (Treppen, Saeulen ... mit richtiger Richtung)', s90 >= 0 && n1 >= 78 && wrong < 40, `${n1}/80 gedreht richtig, ${wrong}/80 noch wie vorher, ${s90} s`)
      const c1 = await ask(`astructure check ${id}`)
      const cm1 = c1.match(/gold=true sky=true .*loot=(\d+)\/(\d+) .*at (-?\d+) (-?\d+) (-?\d+)/)
      ok('Drehen 90: Goldblock, freier Himmel und Truhen da', !!cm1 && Number(cm1[1]) === Number(cm1[2]) - 1, c1)
      const m1 = await ask(`data get block ${lootPos(0, 1)} Items[0]`), e1 = await ask(`data get block ${lootPos(1, 1)} Items`)
      ok('Drehen 90: Truheninhalt bleibt', /diamond_block/.test(m1) && /7/.test(m1), m1.slice(0, 200))
      ok('Drehen 90: leere Truhe wird nicht neu gefuellt', !/id:/.test(e1), e1.slice(0, 200))
      const al = await ask('a altar list')
      ok('Drehen 90: Altar steht auf dem neuen Goldblock', !!cm1 && al.includes(`${cm1[3]} ${Number(cm1[4]) + 1} ${cm1[5]}`), al)
      ok('Drehen 90: Ausrichtung gespeichert', /rotation: 90/.test(site()) && !/rotate_to/.test(site()), site().replace(/\s+/g, ' '))
      await ask(`a struktur rotate ${id} 180`)
      await waitDone()
      const n3 = await check(3)
      ok('Drehen 90+180: steht auf 270 Grad', n3 >= 78 && /rotation: 270/.test(site()), `${n3}/80`)
      await ask(`a struktur rotate ${id} -270`)
      await waitDone()
      const n4 = await check(0)
      const m4 = await ask(`data get block ${lootPos(0, 0)} Items[0]`), al4 = await ask('a altar list')
      ok('Drehen zurueck: alles wieder wie am Anfang', n4 >= 78 && !/rotation/.test(site()) && /diamond_block/.test(m4) && al4.includes(`${gold0[0]} ${gold0[1] + 1} ${gold0[2]}`), `${n4}/80 | ${m4.slice(0, 80)} | ${al4}`)
      await cmd(a, 'a altar remove donnerhammer', 800)
      con(`forceload remove ${ox} ${oz} ${ox + W} ${oz + L}`)
    }
    // Biom-Regeln: in der flachen Welt (nur Ebene) darf z.B. der Zeus-Tempel NICHT geplant werden
    // Entfernen: Struktur weg, natuerliches Gelaende (hier: flache Welt) wieder da
    {
      const l = lines.find(m => m.startsWith('CHECK thunder_hammer ')) || ''
      const mm = l.match(/at (-?\d+) (-?\d+) (-?\d+)/)
      a.chatLog.length = 0
      await cmd(a, 'astructure remove thunder_hammer', 1500)
      let doneR = false, lastR = ''
      const tR = Date.now()
      while (Date.now() - tR < 6 * 60 * 1000) {
        a.chatLog.length = 0
        await cmd(a, 'astructure status', 2500)
        lastR = a.chatLog.join(' | ')
        if (/Nichts im Bau/.test(lastR)) { doneR = true; break }
        await sleep(5000)
      }
      ok('Entfernen: laeuft durch', doneR, lastR + ` (${Math.round((Date.now() - tR) / 1000)} s)`)
      if (mm) {
        const V3 = require('vec3')
        const [gx, gy, gz] = [Number(mm[1]), Number(mm[2]), Number(mm[3])]
        await cmd(a, `tp TestBot ${gx + 0.5} -55 ${gz + 0.5}`, 5000)
        const g = a.blockAt(new V3(gx, gy, gz))
        const ground = a.blockAt(new V3(gx, -61, gz))
        const above = a.blockAt(new V3(gx + 3, -58, gz + 3))
        ok('Entfernen: Goldblock und Tempel weg, flaches Gelaende wieder da', g && g.name.endsWith('air') && ground && ground.name === 'grass_block' && above && above.name.endsWith('air'),
          `gold=${g && g.name} boden=${ground && ground.name} darueber=${above && above.name}`)
      }
    }
    a.chatLog.length = 0
    await cmd(a, 'astructure place auto', 8000)
    ok('place auto: antwortet', a.chatLog.some(m => /Alle noch nicht gebauten Strukturen/.test(m)), a.chatLog.slice(0, 2).join(' | '))
    ok('Biom-Regel: Zeus-Tempel wird ohne Mesa nicht geplant', a.chatLog.some(m => /Sanctuary of Zeus: kein passendes Biom/.test(m)), a.chatLog.filter(m => /Zeus/.test(m)).join(' | '))
    ok('Strukturen: alle Bloecke/Zustaende erkannt', lines.some(m => m.startsWith('CHECK invalid_states=0 ')), lines.find(m => m.includes('invalid')) || '')
    // Bot schaut selbst nach: Goldblock beim Kirschbluetenschrein + Gewitterkammer
    for (const id of ['blood_moon_katana', 'chronos_zepter', 'shadow_blade']) {
      const l = lines.find(m => m.startsWith('CHECK ' + id + ' ')) || ''
      const mm = l.match(/at (-?\d+) (-?\d+) (-?\d+)/)
      if (!mm) { ok(`Bot sieht Goldblock (${id})`, false, 'keine Koordinaten'); continue }
      const [gx, gy, gz] = [Number(mm[1]), Number(mm[2]), Number(mm[3])]
      await cmd(a, `tp TestBot ${gx + 0.5} ${gy + 1} ${gz + 0.5}`, 5000)
      const V3 = require('vec3')
      const bl = a.blockAt(new V3(gx, gy, gz))
      const above = a.blockAt(new V3(gx, gy + 1, gz))
      ok(`Bot sieht Goldblock (${id})`, bl && bl.name === 'gold_block' && above && above.name.endsWith('air'), `${bl && bl.name} / darueber ${above && above.name}`)
      // Baeume: jeder Stamm/Ast muss ueber Flaechen (nicht nur Ecken) mit dem Boden verbunden sein
      await sleep(4000)
      const isWood = n => /(_log|_wood|_stem|_hyphae)$/.test(n) && !/stripped/.test(n)
      const woodPos = a.findBlocks({ point: new V3(gx, gy, gz), maxDistance: 75, count: 30000, matching: b => b && isWood(b.name) })
      const key = p => `${p.x},${p.y},${p.z}`
      const wood = new Set(woodPos.map(key))
      const seen = new Set()
      let groups = 0
      const floating = []
      const dirs = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]]
      for (const p0 of woodPos) {
        if (seen.has(key(p0))) continue
        groups++
        const stack = [p0]; seen.add(key(p0))
        let held = false, size = 0, cherry = false, rooted = false
        while (stack.length) {
          const p = stack.pop(); size++
          if (/cherry/.test(a.blockAt(p).name)) cherry = true
          const under = a.blockAt(p.offset(0, -1, 0))
          if (under && /grass_block|dirt|podzol|moss_block/.test(under.name)) rooted = true
          for (const [dx, dy, dz] of dirs) {
            const q = p.offset(dx, dy, dz)
            if (wood.has(key(q))) { if (!seen.has(key(q))) { seen.add(key(q)); stack.push(q) } continue }
            if (held) continue
            const b = a.blockAt(q)
            if (b && b.boundingBox === 'block' && !/leaves|air|petals/.test(b.name)) held = true
          }
        }
        // Kirschbaeume muessen ueber ihr Holz bis zur Erde reichen (nicht nur an Daechern/Mauern haengen)
        if (cherry ? !rooted : !held) floating.push(`${size}x ${a.blockAt(p0).name} bei ${key(p0)}`)
      }
      ok(`Baeume/Holz verbunden (${id})`, floating.length === 0, `${woodPos.length} Holzbloecke in ${groups} Gruppen, ohne Halt: ${floating.length}${floating.length ? ' - ' + floating.slice(0, 6).join('; ') : ''}`)
    }
    // Strukturen lassen sich nicht sprengen (TNT), normales Gelaende schon
    {
      const V3 = require('vec3')
      const l = lines.find(m => m.startsWith('CHECK bergspalter ')) || ''
      const mm = l.match(/at (-?\d+) (-?\d+) (-?\d+)/)
      const solidAround = (cx, cy, cz) => {
        let n = 0
        for (let x = -3; x <= 3; x++) for (let y = -3; y <= 3; y++) for (let z = -3; z <= 3; z++) {
          const bl = a.blockAt(new V3(cx + x, cy + y, cz + z)); if (bl && !bl.name.endsWith('air') && bl.name !== 'light') n++
        }
        return n
      }
      const boom = async (x, y, z) => {
        await cmd(a, `tp TestBot ${x + 0.5} ${y + 12} ${z + 0.5}`, 4000)
        const b0 = solidAround(x, y, z)
        con(`summon minecraft:tnt ${x} ${y} ${z} {fuse:1}`)
        await sleep(2500)
        return [b0, solidAround(x, y, z)]
      }
      if (mm) {
        const [gx, gy, gz] = [Number(mm[1]), Number(mm[2]), Number(mm[3])]
        const [s0, s1] = await boom(gx - 9, gy, gz)
        ok('Strukturen: TNT zerstoert nichts', s0 > 0 && s0 === s1, `${s0} -> ${s1} feste Bloecke`)
      } else ok('Strukturen: TNT zerstoert nichts', false, 'keine Koordinaten')
      const [o0, o1] = await boom(300, -61, 300)
      ok('Kontrolle: TNT sprengt normales Gelaende', o1 < o0, `${o0} -> ${o1}`)
    }
    // Daten bleiben gespeichert, nichts wird doppelt gebaut
    a.chatLog.length = 0
    await cmd(a, 'astructure build all', 2000)
    await cmd(a, 'astructure status', 2000)
    ok('Strukturen: werden nicht doppelt gebaut', a.chatLog.some(m => /Nichts im Bau/.test(m)), a.chatLog.join(' | '))
  }

  // ---------------------------------------------------------------- Beutepools: je 100 Test-Truhen (in Strukturen echter Groesse)
  {
    const BAD_ITEM = /(ender_pearl|ender_eye|totem|_helmet|_chestplate|_leggings|_boots|horse_armor|_spear|\bmace|heavy_core|end_crystal|tnt_minecart|elytra|netherite)/
    const OK_POTION = /^(swiftness|fire_resistance|water_breathing|night_vision|leaping|slow_falling)$/
    const BAD_ENCH = /^(protection|blast_protection|projectile_protection|fire_protection|thorns|mending|lunge)$/
    for (const pool of ['frost_scythe', 'dragons_crossbow', 'poseidons_trident', 'shadow_blade', 'blood_moon_katana', 'thunder_hammer', 'chronos_zepter', 'bergspalter']) {
      a.chatLog.length = 0
      await cmd(a, `astructure loottest ${pool} 100`, 4000)
      const head = a.chatLog.find(m => m.startsWith('LOOTTEST ' + pool + ' ')) || ''
      const ench = a.chatLog.find(m => m.startsWith('LOOTENCH ' + pool)) || ''
      const rows = a.chatLog.filter(m => m.startsWith('LOOT '))
      for (const r of [head, ench, ...rows]) results.push('     ' + r)
      const num = k => Number((head.match(new RegExp(k + '=([\\d.]+)')) || [])[1] || -1)
      ok(`Beute ${pool}: 100 Truhen getestet`, head !== '' && rows.length > 8, head)
      ok(`Beute ${pool}: jede Truhe mind. 18 Plaetze belegt`, num('slots_min') >= 18, 'slots_min=' + num('slots_min'))
      ok(`Beute ${pool}: max. 2 Goldaepfel je Truhe`, num('gaps_truhe_max') >= 0 && num('gaps_truhe_max') <= 2, 'gaps_truhe_max=' + num('gaps_truhe_max'))
      if (pool === 'shadow_blade') {
        // Engulfed City: genau 4 Truhen mit je 2 OP-Gapples, dazu hoechstens 8 normale Goldaepfel
        ok(`Beute ${pool}: genau 4 Truhen mit je 2 OP-Gapples`, num('op_struktur_min') === 8 && num('op_struktur_max') === 8 && num('op_truhen_min') === 4 && num('op_truhen_max') === 4,
          `OP ${num('op_struktur_min')}-${num('op_struktur_max')} in ${num('op_truhen_min')}-${num('op_truhen_max')} Truhen`)
        ok(`Beute ${pool}: max. 8 OP + 8 normale Goldaepfel je Struktur`, num('gaps_struktur_max') >= 8 && num('gaps_struktur_max') <= 16,
          'gaps_struktur_avg=' + num('gaps_struktur_avg') + ' max=' + num('gaps_struktur_max'))
      } else {
      ok(`Beute ${pool}: max. 8 Goldaepfel je Struktur`, num('gaps_struktur_max') >= 0 && num('gaps_struktur_max') <= 8,
        'gaps_struktur_avg=' + num('gaps_struktur_avg') + ' max=' + num('gaps_struktur_max'))
      ok(`Beute ${pool}: im Schnitt 3-7 Goldaepfel je Struktur`, num('gaps_struktur_avg') >= 3 && num('gaps_struktur_avg') <= 7, 'gaps_struktur_avg=' + num('gaps_struktur_avg'))
      }
      const bad = rows.filter(r => BAD_ITEM.test(r.split(' ')[1]))
      ok(`Beute ${pool}: keine Ruestung/Perlen/Totems/gebannten Items`, bad.length === 0, bad.join(' | '))
      const pots = rows.filter(r => /^LOOT (splash_|lingering_)?potion\(/.test(r))
      const badPot = pots.filter(r => !OK_POTION.test(r.match(/potion\(([^)]+)\)/)[1]))
      const potN = pots.reduce((n, r) => n + Number(r.match(/gesamt=(\d+)/)[1]), 0)
      ok(`Beute ${pool}: nur schwache Traenke, wenige`, badPot.length === 0 && potN <= 40, potN + ' Traenke in 100 Truhen ' + badPot.join(' | '))
      const lv = [...ench.matchAll(/ (\w+)=(\d+)/g)].map(m => [m[1], Number(m[2])])
      const badE = lv.filter(([e, l]) => BAD_ENCH.test(e) || l > 3)
      ok(`Beute ${pool}: Verzauberungen hoechstens Stufe 3, kein Schutz/Mending`, ench !== '' && badE.length === 0, ench)
    }
  }

  await cmd(a, 'a altar remove all')
  a.quit()
  await sleep(1000)
  if (process.env.SERVER_LOG) {
    const log = fs.readFileSync(process.env.SERVER_LOG, 'utf8')
    ok('Keine "unrecognized recipe"-Fehler fuer ArtifactSMP', !/unrecognized recipe.*artifactsmp/i.test(log))
    ok('Pack-Debug: Selbsttest ueber localhost ok', /\[Pack-Debug\] Selbsttest http:\/\/127\.0\.0\.1.*SHA-1 stimmt/.test(log))
    ok('Pack-Debug: Downloads werden protokolliert', /\[Pack-Debug\] HTTP GET .* -> 200/.test(log))
    ok('Pack-Debug: Client-Status wird protokolliert', /\[Pack-Debug\] Status von TestBot/.test(log))
  }
  fs.writeFileSync('results.txt', results.join('\n') + '\n')
  console.log('\n==== Ergebnis ====\n' + results.join('\n'))
  process.exit(failed ? 1 : 0)
}

main().catch(e => {
  console.error('Test abgebrochen:', e)
  fs.writeFileSync('results.txt', results.join('\n') + `\nFAIL Abbruch: ${e.message}\n`)
  process.exit(1)
})
