const h = db.getSiblingDB("hartura_dev");

h.pantry.createIndex(
  { householdId: 1, normalizedName: 1 },
  { name: "household_normalized" }
);

printjson(h.pantry.getIndexes().map(i => i.name));