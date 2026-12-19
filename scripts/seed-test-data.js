/*
 * Popula e corrige dados de teste do Hartura no MongoDB.
 *
 * O script NÃO altera nada por padrão (dry-run): só imprime o que faria.
 * Para gravar, defina SEED_APPLY=true. Faça backup/snapshot antes (Atlas).
 *
 * Uso (na raiz do repositório, PowerShell):
 *   $env:SEED_EMAIL = "seu-email-google@gmail.com"   # usuário que já fez login na API
 *   mongosh "$env:MONGODB_URI" --quiet --file scripts/seed-test-data.js
 *   $env:SEED_APPLY = "true"
 *   mongosh "$env:MONGODB_URI" --quiet --file scripts/seed-test-data.js
 *
 * Variáveis opcionais:
 *   SEED_DB     banco a usar (padrão: o banco da URI)
 *   SEED_DIR    pasta dos JSONs (padrão: scripts/seed)
 *   SEED_REPAIR "false" para só inserir os dados de teste, sem corrigir os existentes.
 *               A correção padrão percorre TODOS os households nas três coleções.
 *
 * Passos:
 *   1. Insere/atualiza (upsert) 10 itens de despensa e 5 listas com itens completos
 *      para o usuário informado, e cria as compras das listas COMPLETED.
 *   2. Corrige documentos existentes em lists, pantry e purchases: preenche campos
 *      ausentes, recalcula normalizedName, status da despensa, totais e subtotais.
 *
 * Idempotente: pantry é identificada por householdId + normalizedName; listas por
 * householdId + name; compras por householdId + listId.
 */
const fs = require("fs");
const crypto = require("crypto");

const APPLY = process.env.SEED_APPLY === "true";
const REPAIR = process.env.SEED_REPAIR !== "false";
const EMAIL = (process.env.SEED_EMAIL || "").trim();
const DIR = process.env.SEED_DIR || "scripts/seed";
const DB = process.env.SEED_DB ? db.getSiblingDB(process.env.SEED_DB) : db;

const LIST_TYPES = ["WEEKLY", "MONTHLY", "ONE_OFF"];
const LIST_STATUSES = ["DRAFT", "ACTIVE", "COMPLETED", "ARCHIVED"];
const LOCATIONS = ["PANTRY", "FRIDGE", "FREEZER", "CLEANING"];
const CLASS_PREFIX = "com.hartura.";

// ---------- utilidades (espelham TextNormalizer e PantryStatusCalculator do backend) ----------
function normalize(value) {
  if (value === null || value === undefined || String(value).trim() === "") return null;
  return String(value).normalize("NFD").replace(/[\u0300-\u036f]/g, "").trim().toLowerCase().replace(/\s+/g, " ");
}

function pantryStatus(quantity, minQuantity) {
  const qty = quantity || 0;
  const min = minQuantity || 0;
  if (min <= 0) return qty > 0 ? "OK" : "CRITICAL";
  if (qty > min * 1.5) return "OK";
  if (qty > min) return "LOW";
  return "CRITICAL";
}

// Aceita número, string ou Decimal128 (como o Spring pode ter gravado).
function num(value) {
  if (value === null || value === undefined || value === "") return null;
  const n = Number(value.toString());
  return Number.isFinite(n) ? n : null;
}

const round = (n, places) => Math.round(n * 10 ** places) / 10 ** places;
const dec = (n) => NumberDecimal(String(n));
const daysAgo = (days) => new Date(Date.now() - days * 86400000);
const isDate = (v) => Object.prototype.toString.call(v) === "[object Date]";
const text = (v, fallback) => (typeof v === "string" && v.trim() !== "" ? v.trim() : fallback);

function itemId(item) {
  const id = text(item.id, null);
  const legacy = item._id == null ? null : text(item._id.toString(), null);
  if (id && legacy && id !== legacy) {
    throw new Error("Item com id e _id divergentes; revise antes de executar o seed.");
  }
  return id || legacy;
}

function readJson(name) {
  return JSON.parse(fs.readFileSync(DIR + "/" + name, "utf8"));
}

const stats = {};
function count(key, n = 1) {
  stats[key] = (stats[key] || 0) + n;
}

function flush(collection, ops) {
  if (ops.length === 0) return;
  if (APPLY) DB.getCollection(collection).bulkWrite(ops, { ordered: false });
  ops.length = 0;
}

// ---------- usuário ----------
if (!EMAIL) {
  print("Defina SEED_EMAIL com o e-mail do usuário que já fez login na API.");
  quit(1);
}
const user = DB.users.findOne({ email: EMAIL }) || DB.users.findOne({ email: EMAIL.toLowerCase() });
if (!user) {
  print("Usuário não encontrado em '" + DB.getName() + ".users' para " + EMAIL + ". Faça login na API uma vez antes.");
  quit(1);
}
const ownerId = user._id.toString();
const householdId = user.householdId || ownerId;
print((APPLY ? "[APLICANDO]" : "[DRY-RUN]") + " banco=" + DB.getName() + " usuario=" + EMAIL + " householdId=" + householdId);

// ---------- 1. dados de teste ----------
function seedPantry() {
  const items = readJson("pantry-items.json");
  const ops = [];
  const now = new Date();
  for (const item of items) {
    const normalizedName = normalize(item.name);
    const quantity = item.quantity;
    ops.push({
      updateOne: {
        filter: { householdId, normalizedName },
        update: {
          $set: {
            _class: CLASS_PREFIX + "pantry.PantryItem",
            ownerId, householdId,
            name: item.name, normalizedName,
            quantity: dec(quantity), unit: item.unit, category: item.category,
            location: item.location, minQuantity: dec(item.minQuantity),
            status: pantryStatus(quantity, item.minQuantity),
            purchaseCount: NumberInt(item.purchaseCount),
            lastPurchasedAt: daysAgo(3), updatedAt: now,
          },
          $setOnInsert: { createdAt: daysAgo(60), firstPurchasedAt: daysAgo(60) },
        },
        upsert: true,
      },
    });
  }
  count("pantry upsert", ops.length);
  flush("pantry", ops);
}

function seedLists() {
  const lists = readJson("lists.json");
  const now = new Date();
  for (const list of lists) {
    const savedList = DB.lists.findOne({ householdId, name: list.name });
    const previous = Array.isArray(savedList?.items) ? [...savedList.items] : [];
    const usedIds = new Set();
    const items = list.items.map((i) => {
      const index = previous.findIndex((old) => normalize(old.name) === normalize(i.name));
      const old = index >= 0 ? previous.splice(index, 1)[0] : null;
      const id = (old && itemId(old)) || crypto.randomUUID();
      if (usedIds.has(id)) throw new Error("Lista do seed contém IDs de item duplicados.");
      usedIds.add(id);
      return {
        id,
        name: i.name, normalizedName: normalize(i.name),
        quantity: dec(i.quantity), unit: i.unit, category: i.category,
        checked: i.checked, price: dec(i.price), notes: i.notes,
      };
    });
    const total = round(list.items.reduce((s, i) => s + i.price * i.quantity, 0), 2);
    const completedAt = list.completedDaysAgo !== undefined ? daysAgo(list.completedDaysAgo) : null;
    const createdAt = daysAgo(list.createdDaysAgo);
    const set = {
      _class: CLASS_PREFIX + "list.ShoppingList",
      ownerId, householdId, name: list.name, type: list.type, status: list.status,
      items, totalEstimated: dec(total), createdAt, updatedAt: completedAt || now,
    };
    if (completedAt) set.completedAt = completedAt;
    count("lists upsert");
    if (APPLY) {
      DB.lists.updateOne({ householdId, name: list.name }, { $set: set }, { upsert: true });
    }

    if (list.status !== "COMPLETED") continue;
    const saved = DB.lists.findOne({ householdId, name: list.name });
    const purchaseItems = list.items.filter((i) => i.checked).map((i) => ({
      name: i.name, normalizedName: normalize(i.name),
      quantity: dec(i.quantity), unit: i.unit, category: i.category,
      price: dec(i.price), subtotal: dec(round(i.price * i.quantity, 2)),
    }));
    const purchaseTotal = round(list.items.filter((i) => i.checked).reduce((s, i) => s + i.price * i.quantity, 0), 2);
    const listId = saved ? saved._id.toString() : "(gerado ao aplicar)";
    count("purchases upsert");
    if (APPLY) {
      DB.purchases.updateOne(
        { householdId, listId },
        {
          $set: {
            _class: CLASS_PREFIX + "purchase.Purchase",
            listId, listName: list.name, ownerId, householdId, items: purchaseItems,
            total: dec(purchaseTotal), itemCount: purchaseItems.length,
            completedAt, listType: list.type, createdAt: completedAt,
          },
        },
        { upsert: true },
      );
    }
  }
}

// ---------- 2. correção dos dados existentes ----------
const householdCache = {};
function householdOf(ownerIdValue) {
  if (!ownerIdValue) return null;
  if (householdCache[ownerIdValue] === undefined) {
    let owner = null;
    try { owner = DB.users.findOne({ _id: ObjectId(ownerIdValue) }); } catch (e) { owner = null; }
    householdCache[ownerIdValue] = owner ? (owner.householdId || owner._id.toString()) : null;
  }
  return householdCache[ownerIdValue];
}

function differs(oldValue, newValue) {
  if (newValue && newValue._bsontype) return num(oldValue) !== num(newValue);
  if (isDate(newValue) || isDate(oldValue)) {
    return !isDate(oldValue) || !isDate(newValue) || oldValue.getTime() !== newValue.getTime();
  }
  if (Array.isArray(newValue)) return JSON.stringify(oldValue) !== JSON.stringify(newValue);
  return oldValue === undefined || oldValue === null || String(oldValue) !== String(newValue);
}

function plan(collection, doc, desired, label) {
  const set = {};
  for (const key of Object.keys(desired)) {
    if (differs(doc[key], desired[key])) set[key] = desired[key];
  }
  const keys = Object.keys(set);
  if (keys.length === 0) return null;
  keys.forEach((k) => count(label + " campo corrigido: " + k));
  count(label + " documentos a corrigir");
  return { updateOne: { filter: { _id: doc._id }, update: { $set: set } } };
}

function ownerFields(doc, label) {
  const out = {};
  const household = doc.householdId || householdOf(doc.ownerId);
  if (household) out.householdId = household;
  else count(label + " sem ownerId/householdId (corrigir manualmente)");
  return out;
}

function repairLists() {
  const ops = [];
  DB.lists.find({}).forEach((doc) => {
    const created = isDate(doc.createdAt) ? doc.createdAt : (isDate(doc.completedAt) ? doc.completedAt : (isDate(doc.updatedAt) ? doc.updatedAt : new Date()));
    const status = LIST_STATUSES.includes(doc.status) ? doc.status : "ACTIVE";
    const items = (Array.isArray(doc.items) ? doc.items : []).map((item) => {
      const quantity = num(item.quantity);
      const price = num(item.price);
      const name = text(item.name, "Item sem nome");
      return {
        id: itemId(item) || crypto.randomUUID(),
        name, normalizedName: normalize(name),
        quantity: dec(quantity !== null && quantity > 0 ? quantity : 1),
        unit: text(item.unit, "un"), category: text(item.category, "Outros"),
        checked: item.checked === true,
        price: dec(price !== null && price >= 0 ? price : 0),
        notes: typeof item.notes === "string" ? item.notes : "",
      };
    });
    const total = round(items.reduce((s, i) => s + num(i.price) * num(i.quantity), 0), 2);
    const desired = Object.assign(ownerFields(doc, "lists"), {
      name: text(doc.name, "Lista sem nome"),
      type: LIST_TYPES.includes(doc.type) ? doc.type : "WEEKLY",
      status, createdAt: created, updatedAt: isDate(doc.updatedAt) ? doc.updatedAt : created,
      items: items, totalEstimated: dec(total),
    });
    if (status === "COMPLETED" && !isDate(doc.completedAt)) desired.completedAt = desired.updatedAt;
    // itens: compara por valor normalizado para não reescrever listas já corretas
    const sameItems = Array.isArray(doc.items) && doc.items.length === items.length && doc.items.every((old, idx) => {
      const n = items[idx];
      return old.id === n.id && old.name === n.name && old.normalizedName === n.normalizedName &&
        num(old.quantity) === num(n.quantity) && old.unit === n.unit && old.category === n.category &&
        old.checked === n.checked && num(old.price) === num(n.price) && old.notes === n.notes;
    });
    if (sameItems) delete desired.items;
    if (num(doc.totalEstimated) === total) delete desired.totalEstimated;
    const op = plan("lists", doc, desired, "lists");
    if (op) ops.push(op);
    count("lists analisadas");
    if (ops.length >= 500) flush("lists", ops);
  });
  flush("lists", ops);
}

function repairPantry() {
  const ops = [];
  const seen = {};
  DB.pantry.find({}).forEach((doc) => {
    const created = isDate(doc.createdAt) ? doc.createdAt : (isDate(doc.updatedAt) ? doc.updatedAt : new Date());
    const quantity = num(doc.quantity);
    const min = num(doc.minQuantity);
    const q = quantity !== null && quantity >= 0 ? quantity : 0;
    const m = min !== null && min >= 0 ? min : 0;
    const name = text(doc.name, "Item sem nome");
    const normalizedName = normalize(name);
    const fields = Object.assign(ownerFields(doc, "pantry"), {
      name, normalizedName,
      quantity: dec(q), minQuantity: dec(m),
      unit: text(doc.unit, "un"), category: text(doc.category, "Outros"),
      location: LOCATIONS.includes(doc.location) ? doc.location : "PANTRY",
      status: pantryStatus(q, m),
      purchaseCount: NumberInt(Number.isInteger(num(doc.purchaseCount)) && num(doc.purchaseCount) >= 0 ? num(doc.purchaseCount) : 0),
      createdAt: created, updatedAt: isDate(doc.updatedAt) ? doc.updatedAt : created,
      firstPurchasedAt: isDate(doc.firstPurchasedAt) ? doc.firstPurchasedAt : created,
      lastPurchasedAt: isDate(doc.lastPurchasedAt) ? doc.lastPurchasedAt : (isDate(doc.firstPurchasedAt) ? doc.firstPurchasedAt : created),
    });
    if (num(doc.quantity) === q) delete fields.quantity;
    if (num(doc.minQuantity) === m) delete fields.minQuantity;
    const key = (fields.householdId || doc.householdId) + "|" + normalizedName;
    if (seen[key]) count("pantry duplicados household+nome (mesclar manualmente): " + normalizedName);
    seen[key] = true;
    const op = plan("pantry", doc, fields, "pantry");
    if (op) ops.push(op);
    count("pantry analisados");
    if (ops.length >= 500) flush("pantry", ops);
  });
  flush("pantry", ops);
}

function repairPurchases() {
  const ops = [];
  DB.purchases.find({}).forEach((doc) => {
    const completed = isDate(doc.completedAt) ? doc.completedAt : (isDate(doc.createdAt) ? doc.createdAt : new Date());
    const items = (Array.isArray(doc.items) ? doc.items : []).map((item) => {
      const quantity = num(item.quantity);
      const price = num(item.price);
      const q = quantity !== null && quantity > 0 ? quantity : 1;
      const p = price !== null && price >= 0 ? price : 0;
      const name = text(item.name, "Item sem nome");
      return {
        name, normalizedName: normalize(name), quantity: dec(q),
        unit: text(item.unit, "un"), category: text(item.category, "Outros"),
        price: dec(p), subtotal: dec(round(p * q, 2)),
      };
    });
    const total = round(items.reduce((s, i) => s + num(i.subtotal), 0), 2);
    const sameItems = Array.isArray(doc.items) && doc.items.length === items.length && doc.items.every((old, idx) => {
      const n = items[idx];
      return old.name === n.name && old.normalizedName === n.normalizedName && num(old.quantity) === num(n.quantity) &&
        old.unit === n.unit && old.category === n.category && num(old.price) === num(n.price) && num(old.subtotal) === num(n.subtotal);
    });
    const desired = Object.assign(ownerFields(doc, "purchases"), {
      listName: text(doc.listName, "Compra"),
      listType: LIST_TYPES.includes(doc.listType) ? doc.listType : "WEEKLY",
      itemCount: NumberInt(items.length),
      completedAt: completed, createdAt: isDate(doc.createdAt) ? doc.createdAt : completed,
    });
    if (!sameItems) desired.items = items;
    if (num(doc.total) !== total) desired.total = dec(total);
    if (!doc.listId) count("purchases sem listId (corrigir manualmente)");
    const op = plan("purchases", doc, desired, "purchases");
    if (op) ops.push(op);
    count("purchases analisadas");
    if (ops.length >= 500) flush("purchases", ops);
  });
  flush("purchases", ops);
}

seedPantry();
seedLists();
if (REPAIR) {
  repairLists();
  repairPantry();
  repairPurchases();
}

print("\nResumo:");
Object.keys(stats).sort().forEach((k) => print("  " + k + ": " + stats[k]));
if (!APPLY) print("\nNada foi gravado. Rode novamente com SEED_APPLY=true para aplicar.");
