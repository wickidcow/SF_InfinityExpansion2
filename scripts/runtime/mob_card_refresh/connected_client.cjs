'use strict'
const fs = require('node:fs')
const path = require('node:path')
const { createRequire } = require('node:module')
const [portText, deps, receiptDir] = process.argv.slice(2)
const port = Number(portText)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw new Error('Invalid loopback port')
const load = createRequire(path.resolve(deps, 'package.json'))
if (load('minecraft-protocol/package.json').version !== '1.68.0') throw new Error('Unexpected protocol version')
const protocol = load('minecraft-protocol')
const client = protocol.createClient({host:'127.0.0.1', port, username:'IE2CardProbe', auth:'offline',
  version:'1.21.11', disableChatSigning:true, clientSettings:{viewDistance:2,enableServerListing:false}})
let loaded = false, windowId = null, stateId = null, nextPhase = 0, done = false
let lastPhaseTime = 0
const deadline = setTimeout(() => fail(new Error('Connected card client deadline')), 90000)
function fail(error) {
  if (done) return
  done = true; console.error(error); clearTimeout(deadline); clearInterval(tick)
  client.end('fixture failure'); process.exitCode = 1
}
client.on('error', fail)
client.on('kick_disconnect', p => fail(new Error('Kicked: '+JSON.stringify(p))))
client.on('end', reason => { if (!done) fail(new Error('Unexpected disconnect: '+reason)) })
client.on('position', p => {
  client.write('teleport_confirm',{teleportId:p.teleportId})
  if (!loaded) { loaded = true; client.write('player_loaded',{}); console.log('IE2_CLIENT_LOADED') }
})
client.on('chunk_batch_finished', () => client.write('chunk_batch_received',{chunksPerTick:10}))
client.on('open_window', p => { windowId=p.windowId; stateId=null; console.log('IE2_OPEN_WINDOW',windowId) })
for (const name of ['window_items','set_slot']) {
  client.on(name,p => { if (p.windowId===windowId) stateId=p.stateId })
}
const tick = setInterval(() => {
  try {
    if (!loaded || client.state!==protocol.states.PLAY || done) return
    client.write('tick_end',{})
    const complete = path.join(receiptDir,'connected-complete.txt')
    if (fs.existsSync(complete)) {
      if (nextPhase!==4 || fs.readFileSync(complete,'utf8').trim()!=='PASS') throw new Error('Invalid server completion')
      done=true; clearInterval(tick); clearTimeout(deadline)
      console.log('PASS actual network inventory clicks: '+nextPhase)
      client.end('fixture complete')
      return
    }
    if (windowId===null || stateId===null || nextPhase>=4) return
    const phaseFile = path.join(receiptDir,'connected-phase.txt')
    if (!fs.existsSync(phaseFile)) return
    const match = /^(\d+):(\d+)\s*$/.exec(fs.readFileSync(phaseFile,'utf8'))
    if (!match) return // server may be between truncate and write
    const phase=Number(match[1]), slot=Number(match[2])
    if (phase!==nextPhase || slot<0 || slot>=54) return
    if (!lastPhaseTime) {lastPhaseTime=Date.now();return}
    if (Date.now()-lastPhaseTime<200) return
    console.log('IE2_CLICK',phase,windowId,stateId,slot)
    client.write('window_click',{windowId,stateId,slot,mouseButton:0,mode:0,changedSlots:[],cursorItem:undefined})
    nextPhase++; lastPhaseTime=0
  } catch (error) { fail(error) }
},50)
