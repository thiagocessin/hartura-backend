const collectionName = "list_completion_idempotency";

if (!db.getCollectionNames().includes(collectionName)) {
  db.createCollection(collectionName);
}

db.getCollection(collectionName).createIndex(
  { expiresAt: 1 },
  { name: "list_completion_expires_at", expireAfterSeconds: 0 }
);

printjson(db.getCollection(collectionName).getIndexes());
