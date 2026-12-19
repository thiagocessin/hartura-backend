const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const script = fs.readFileSync(path.join(__dirname, "seed-test-data.js"), "utf8");

test("seed preserva IDs de itens existentes mesmo após reordenação", () => {
  let list = { items: [
    { name: "Arroz", id: "original" },
    { name: "Leite", _id: "legacy" },
  ] };
  let newId = 0;
  const seed = { name: "Semana", type: "WEEKLY", status: "ACTIVE", createdDaysAgo: 1, items: [
    { name: "Arroz", quantity: 1, unit: "un", category: "", price: 0, checked: false, notes: "" },
    { name: "Leite", quantity: 1, unit: "un", category: "", price: 0, checked: false, notes: "" },
    { name: "Café", quantity: 1, unit: "un", category: "", price: 0, checked: false, notes: "" },
  ] };
  const db = {
    getName: () => "test",
    users: { findOne: () => ({ _id: "user", householdId: "household" }) },
    lists: {
      findOne: () => list,
      updateOne: (filter, update) => { list = update.$set; },
    },
    getCollection: () => ({ bulkWrite: () => {} }),
  };
  const run = () => vm.runInNewContext(script, {
    require: (name) => {
      if (name === "fs") return { readFileSync: (file) => JSON.stringify(file.endsWith("lists.json") ? [seed] : []) };
      if (name === "crypto") return { randomUUID: () => `new-${++newId}` };
      return require(name);
    },
    process: { env: { SEED_APPLY: "true", SEED_REPAIR: "false", SEED_EMAIL: "test@example.invalid" } },
    db,
    NumberDecimal: (value) => Number(value),
    NumberInt: (value) => Number(value),
    print: () => {},
  });

  run();
  assert.deepEqual(Array.from(list.items, (item) => item.id), ["original", "legacy", "new-1"]);
  seed.items.reverse();
  run();
  assert.deepEqual(Array.from(list.items, (item) => item.id), ["new-1", "legacy", "original"]);
});
