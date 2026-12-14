"use strict";
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const frames = fs.readFileSync(process.argv[2], "utf8").trim().split("\n");
assert.equal(frames.length, 2);
const [open, update] = frames.map(JSON.parse);
assert.deepEqual(Object.keys(open).sort(), ["life1", "life2", "result", "seq", "session", "turn", "v"]);
assert.equal(open.seq, 0);
assert.equal(update.seq, 1);
assert.equal(open.session, update.session);

const elements = new Map();
let receive, disconnect;
const context = {
  addCustomMessageListener(namespace, callback) {
    assert.equal(namespace, "urn:x-cast:br.com.mundomagia.duel.v1");
    receive = callback;
  },
  addEventListener(type, callback) {
    assert.equal(type, "disconnect");
    disconnect = callback;
  },
  start() {},
};
vm.runInNewContext(fs.readFileSync(path.join(__dirname, "receiver.js"), "utf8"), {
  cast: { framework: { CastReceiverContext: { getInstance: () => context }, system: { EventType: { SENDER_DISCONNECTED: "disconnect" } } } },
  document: { getElementById(id) {
    if (!elements.has(id)) elements.set(id, {});
    return elements.get(id);
  } },
  performance: { now: () => 1000 },
  setInterval() {},
});

receive({ senderId: "original", data: frames[0] });
assert.equal(elements.get("one").textContent, "100");
receive({ senderId: "other", data: frames[1] });
assert.equal(elements.get("one").textContent, "100");
receive({ senderId: "original", data: frames[1] });
assert.equal(elements.get("one").textContent, "70");
assert.equal(elements.get("two").textContent, "0");
assert.equal(elements.get("status").textContent, "Jogador 1 venceu");
receive({ senderId: "original", data: frames[0] });
assert.equal(elements.get("one").textContent, "70");
disconnect({ senderId: "original" });
receive({ senderId: "original", data: frames[0] });
assert.equal(elements.get("one").textContent, "100");
assert.equal(elements.get("status").textContent, "Sessão encerrada. Aguardando autorização.");
console.log("PASS: production Android payloads consumed by production Cast receiver");
