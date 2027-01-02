"use strict";
const ns="urn:x-cast:br.com.mundomagia.duel.v1";
const ctx=cast.framework.CastReceiverContext.getInstance();
const idleMs=5000, maxSessionMs=1980000, maxSessions=1024;
const seenSessions=new Set();
let sender=null, session=null, seq=-1, idleUntil=0, sessionUntil=0;
const set=(id,v)=>document.getElementById(id).textContent=String(v);
function clear(){sender=null;session=null;seq=-1;idleUntil=0;sessionUntil=0;set("status","Sessão encerrada. Aguardando autorização.");set("one",100);set("two",100);set("round","Turno 0");document.getElementById("p1").value=100;document.getElementById("p2").value=100;}
function bounded(n,lo,hi){return Number.isSafeInteger(n)&&n>=lo&&n<=hi;}
function expire(now){if(sender!==null&&(now>=idleUntil||now>=sessionUntil))clear();}
ctx.addCustomMessageListener(ns,event=>{
  try{
    if(typeof event.senderId!=="string"||!event.senderId)return;
    if(typeof event.data==="string"&&event.data.length>1024)return;
    const x=typeof event.data==="string"?JSON.parse(event.data):event.data;
    if(!x||x.v!==1||typeof x.session!=="string"||!/^[-a-f0-9]{36}$/.test(x.session)||!bounded(x.seq,0,10000)||!bounded(x.life1,0,100)||!bounded(x.life2,0,100)||!bounded(x.turn,0,20)||!bounded(x.result,0,3))return;
    const now=performance.now();
    expire(now);
    if(sender===null){
      // Keep accepted IDs for this receiver instance; evicting an ID would
      // allow a delayed first frame to reopen the corresponding session.
      if(x.seq!==0||seenSessions.has(x.session)||seenSessions.size>=maxSessions)return;
      seenSessions.add(x.session);
      sender=event.senderId;session=x.session;sessionUntil=now+maxSessionMs;
    }
    if(event.senderId!==sender||x.session!==session||x.seq<=seq)return;
    seq=x.seq;idleUntil=now+idleMs;
    set("one",x.life1);set("two",x.life2);document.getElementById("p1").value=x.life1;document.getElementById("p2").value=x.life2;
    set("round","Turno "+x.turn);set("status",["Duelo em andamento","Jogador 1 venceu","Jogador 2 venceu","Empate"][x.result]);
  }catch(_){}
});
ctx.addEventListener(cast.framework.system.EventType.SENDER_DISCONNECTED,event=>{if(event.senderId===sender)clear();});
setInterval(()=>expire(performance.now()),500);
ctx.start();
