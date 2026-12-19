const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const script = fs.readFileSync(path.join(__dirname, "repair-list-item-ids.js"), "utf8");

function run(documents, { apply = false, changeBeforeWrite = false } = {}) {
  const docs = structuredClone(documents);
  const backups = [];
  const output = [];
  let generated = 0;
  const collection = {
    find: () => ({ forEach: (fn) => docs.forEach((doc) => fn(structuredClone(doc))) }),
    findOne: (filter) => {
      const doc = docs.find((d) => d._id === filter._id);
      return doc && JSON.stringify(doc.items) === JSON.stringify(filter.items) ? structuredClone(doc) : null;
    },
    updateOne: (filter, update) => {
      if (changeBeforeWrite) return { matchedCount: 0, modifiedCount: 0 };
      const doc = docs.find((d) => d._id === filter._id);
      if (!doc || JSON.stringify(doc.items) !== JSON.stringify(filter.items)) {
        return { matchedCount: 0, modifiedCount: 0 };
      }
      for (const [field, value] of Object.entries(update.$set || {})) {
        const [, index, key] = field.split(".");
        doc.items[index][key] = value;
      }
      for (const field of Object.keys(update.$unset || {})) {
        const [, index, key] = field.split(".");
        delete doc.items[index][key];
      }
      return { matchedCount: 1, modifiedCount: 1 };
    },
  };
  const context = {
    require: (name) => {
      if (name === "fs") return { writeFileSync: (...args) => backups.push(args) };
      if (name === "crypto") return { randomUUID: () => `generated-${++generated}` };
      return require(name);
    },
    process: { env: {
      REPAIR_DATABASE: "hartura-dev",
      REPAIR_APPLY: String(apply),
      REPAIR_BACKUP_FILE: path.resolve("list-backup.json"),
    } },
    db: { getName: () => "hartura-dev", lists: collection },
    EJSON: { stringify: (value) => JSON.stringify(value) },
    print: (line) => output.push(line),
  };
  const execute = () => vm.runInNewContext(script, context);
  return { docs, backups, output, execute };
}

test("dry-run não grava e identifica formatos legados e IDs ausentes", () => {
  const migration = run([{ _id: "list-1", items: [{ id: "valid" }, { _id: "legacy" }, { name: "item" }] }]);
  migration.execute();

  assert.deepEqual(migration.docs[0].items, [{ id: "valid" }, { _id: "legacy" }, { name: "item" }]);
  assert.equal(migration.backups.length, 0);
  const stats = JSON.parse(migration.output[0]);
  assert.equal(stats.legacyIds, 1);
  assert.equal(stats.generatedIds, 1);
});

test("backup precede correção que preserva campos, referências e IDs existentes", () => {
  const original = { _id: "list-1", other: "preserved", items: [
    { id: "valid", checked: true },
    { _id: "legacy", name: "Arroz", extra: "kept" },
    { name: "Leite", quantity: 2 },
  ] };
  const migration = run([original], { apply: true });
  migration.execute();

  assert.equal(migration.backups.length, 1);
  assert.deepEqual(JSON.parse(migration.backups[0][1]).documents, [original]);
  assert.deepEqual(migration.docs, [{ _id: "list-1", other: "preserved", items: [
    { id: "valid", checked: true },
    { id: "legacy", name: "Arroz", extra: "kept" },
    { id: "generated-1", name: "Leite", quantity: 2 },
  ] }]);
});

test("interrompe em conflito de IDs e em alteração concorrente", () => {
  const conflict = run([{ _id: "list-1", items: [{ id: "a", _id: "b" }] }], { apply: true });
  assert.throws(conflict.execute, /divergentes/);
  assert.equal(conflict.backups.length, 0);

  const concurrent = run([{ _id: "list-1", items: [{ name: "Arroz" }] }], {
    apply: true,
    changeBeforeWrite: true,
  });
  assert.throws(concurrent.execute, /concorrentemente/);
  assert.equal(concurrent.backups.length, 1);
});
