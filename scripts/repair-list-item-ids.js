/*
 * Corrige IDs de listas de TODOS os households do banco conectado.
 * Preserva os outros campos, reaproveita _id e cria IDs apenas se ausentes.
 * Execute com os escritores parados e somente inicie a versão corrigida depois.
 *
 * No mongosh conectado ao banco correto:
 *   process.env.REPAIR_DATABASE = db.getName()
 *   load("scripts/repair-list-item-ids.js") // somente diagnóstico
 *   process.env.REPAIR_BACKUP_FILE = "<caminho absoluto para arquivo novo>"
 *   process.env.REPAIR_APPLY = "true"
 *   load("scripts/repair-list-item-ids.js")
 *
 * O backup contém documentos completos: proteja-o como dados do banco.
 * Se uma atualização concorrente interromper a execução, confira o backup e
 * repita o diagnóstico antes de decidir como proceder.
 */
const fs = require("fs");
const crypto = require("crypto");
const path = require("path");

const expectedDb = process.env.REPAIR_DATABASE;
const apply = process.env.REPAIR_APPLY === "true";
const backupFile = process.env.REPAIR_BACKUP_FILE;
if (!expectedDb || db.getName() !== expectedDb) {
  throw new Error("Defina REPAIR_DATABASE com o nome exato do banco conectado.");
}
if (apply && (!backupFile || !path.isAbsolute(backupFile))) {
  throw new Error("Defina REPAIR_BACKUP_FILE com o caminho absoluto para o backup.");
}

function existingId(value) {
  if (value == null) return null;
  if (typeof value !== "string") throw new Error("ID de item não é uma string.");
  return value.trim() ? value : null;
}

function legacyId(value) {
  if (value == null) return null;
  if (typeof value === "string") return existingId(value);
  if (value._bsontype === "ObjectId") return value.toString();
  throw new Error("_id de item possui tipo inesperado.");
}

const plans = [];
const stats = { lists: 0, items: 0, listsToUpdate: 0, legacyIds: 0, generatedIds: 0 };

db.lists.find({}, { items: 1 }).forEach((list) => {
  stats.lists++;
  if (list.items == null) return;
  if (!Array.isArray(list.items)) throw new Error("Lista possui items que não é um array.");

  const seen = new Set();
  const normalized = list.items.map((item) => {
    if (!item || typeof item !== "object" || Array.isArray(item)) {
      throw new Error("Lista contém um item inválido.");
    }
    stats.items++;
    const id = existingId(item.id);
    const oldId = legacyId(item._id);
    if (id && oldId && id !== oldId) throw new Error("Item contém id e _id divergentes.");
    const current = id || oldId;
    if (current && seen.has(current)) throw new Error("Lista contém IDs de item duplicados.");
    if (current) seen.add(current);
    return { id, oldId, current };
  });

  const set = {};
  const unset = {};
  normalized.forEach((value, index) => {
    if (!value.id) {
      let id = value.oldId;
      if (id) {
        stats.legacyIds++;
      } else {
        do {
          id = crypto.randomUUID();
        } while (seen.has(id));
        seen.add(id);
        stats.generatedIds++;
      }
      set[`items.${index}.id`] = id;
    }
    if (Object.prototype.hasOwnProperty.call(list.items[index], "_id")) {
      unset[`items.${index}._id`] = "";
    }
  });

  if (Object.keys(set).length || Object.keys(unset).length) {
    const update = {};
    if (Object.keys(set).length) update.$set = set;
    if (Object.keys(unset).length) update.$unset = unset;
    plans.push({ id: list._id, items: list.items, update });
  }
});

stats.listsToUpdate = plans.length;
print(JSON.stringify({ mode: apply ? "apply" : "dry-run", database: expectedDb, ...stats }));
if (apply && plans.length) {
  const originals = plans.map((plan) => {
    const original = db.lists.findOne({ _id: plan.id, items: plan.items });
    if (!original) throw new Error("Lista mudou durante o diagnóstico; nenhuma alteração foi aplicada.");
    return original;
  });
  fs.writeFileSync(backupFile, EJSON.stringify({
    database: expectedDb,
    collection: "lists",
    exportedAt: new Date(),
    documents: originals,
  }, null, 2, { relaxed: false }), { flag: "wx" });
  print(`Backup criado para ${originals.length} listas.`);

  let updated = 0;
  for (const plan of plans) {
    const result = db.lists.updateOne({ _id: plan.id, items: plan.items }, plan.update);
    if (result.matchedCount !== 1 || result.modifiedCount !== 1) {
      throw new Error(`Lista alterada concorrentemente; interrompido após ${updated} atualização(ões). Preserve o backup.`);
    }
    updated++;
  }
  print(`Listas corrigidas: ${updated}.`);
}
