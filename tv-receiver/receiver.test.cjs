"use strict";
const assert=require("node:assert/strict"),fs=require("node:fs"),vm=require("node:vm"),path=require("node:path");
const elements=new Map();let receive,disconnect,tick,now=1000,started=false;
const ctx={addCustomMessageListener(ns,fn){assert.equal(ns,"urn:x-cast:br.com.mundomagia.duel.v1");receive=fn;},addEventListener(type,fn){disconnect=fn;},start(){started=true;}};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,"receiver.js"),"utf8"),{
  cast:{framework:{CastReceiverContext:{getInstance:()=>ctx},system:{EventType:{SENDER_DISCONNECTED:"disconnect"}}}},
  document:{getElementById(id){if(!elements.has(id))elements.set(id,{textContent:"",value:0});return elements.get(id);}},
  performance:{now:()=>now},Date:{now:()=>now},setInterval(fn){tick=fn;}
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
send(frame);assert.equal(elements.get("one").textContent,"100");
const next={...frame,session:"22345678-1234-1234-1234-123456789abc"};
send(next,"two");assert.equal(elements.get("one").textContent,"80");
disconnect({senderId:"one"});assert.equal(elements.get("one").textContent,"80");
disconnect({senderId:"two"});assert.equal(elements.get("one").textContent,"100");
send(next,"two");assert.equal(elements.get("one").textContent,"100");
send(next,"one");assert.equal(elements.get("one").textContent,"100");
const third={...frame,session:"32345678-1234-1234-1234-123456789abc"};
send(third,"");assert.equal(elements.get("one").textContent,"100");
send(third);assert.equal(elements.get("one").textContent,"80");
for(let seq=1;seq<495;seq++){now+=4000;send({...third,seq});}
now+=4000;
send({...third,seq:495});assert.equal(elements.get("one").textContent,"100");
send(third);assert.equal(elements.get("one").textContent,"100");
for(let i=3;i<1024;i++){
  const session=i.toString(16).padStart(8,"0")+"-1234-1234-1234-123456789abc";
  send({...frame,session});
  assert.equal(elements.get("one").textContent,"80");
  disconnect({senderId:"one"});
}
send({...frame,session:"42345678-1234-1234-1234-123456789abc"});
assert.equal(elements.get("one").textContent,"100");
console.log("PASS: receptor Web — validação, autoria, replay entre sessões, prazo absoluto e desconexão (CAF fixture)");
