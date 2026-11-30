"use strict";
const assert=require("node:assert/strict"),fs=require("node:fs"),vm=require("node:vm"),path=require("node:path");
const elements=new Map();let receive,disconnect,tick,now=1000,started=false;
const ctx={addCustomMessageListener(ns,fn){assert.equal(ns,"urn:x-cast:br.com.mundomagia.duel.v1");receive=fn;},addEventListener(type,fn){disconnect=fn;},start(){started=true;}};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,"receiver.js"),"utf8"),{
  cast:{framework:{CastReceiverContext:{getInstance:()=>ctx},system:{EventType:{SENDER_DISCONNECTED:"disconnect"}}}},
  document:{getElementById(id){if(!elements.has(id))elements.set(id,{textContent:"",value:0});return elements.get(id);}},
  Date:{now:()=>now},setInterval(fn){tick=fn;}
});
assert.ok(started);
const frame={v:1,session:"12345678-1234-1234-1234-123456789abc",seq:0,life1:80,life2:60,turn:2,result:0};
function send(x,id="one"){receive({senderId:id,data:JSON.stringify(x)});}
send({...frame,life1:101});assert.equal(elements.size,0);
send({...frame,seq:1});assert.equal(elements.size,0);
send(frame);assert.equal(elements.get("one").textContent,"80");
send({...frame,seq:1,life1:50},"intruder");assert.equal(elements.get("one").textContent,"80");
send({...frame,seq:0,life1:10});assert.equal(elements.get("one").textContent,"80");
send({...frame,seq:1,life1:70});assert.equal(elements.get("one").textContent,"70");
now+=5001;tick();assert.equal(elements.get("one").textContent,"100");
send({...frame,seq:2});assert.equal(elements.get("one").textContent,"100");
send(frame);disconnect({senderId:"one"});assert.equal(elements.get("one").textContent,"100");
console.log("PASS: receptor Web — validação, autoria, replay, timeout e desconexão (CAF fixture)");
