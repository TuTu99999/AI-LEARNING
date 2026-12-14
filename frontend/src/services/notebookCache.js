let database;
function open() {
  if (!database) database = new Promise((resolve, reject) => {
    const request = indexedDB.open("easyenglish-notebook", 1);
    request.onupgradeneeded = () => {
      const store = request.result.createObjectStore("items", { keyPath: ["owner", "id"] });
      store.createIndex("owner", "owner");
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => { database = null; reject(new Error("Chưa mở được bộ nhớ sổ tay trên thiết bị.")); };
  });
  return database;
}
async function transaction(mode, operation) {
  const db = await open();
  return new Promise((resolve, reject) => {
    const tx = db.transaction("items", mode);
    let value;
    const request = operation(tx.objectStore("items"));
    request.onsuccess = () => { value = request.result; };
    tx.oncomplete = () => resolve(value);
    tx.onerror = () => reject(tx.error || new Error("Chưa lưu được sổ tay trên thiết bị."));
    tx.onabort = () => reject(tx.error || new Error("Việc lưu sổ tay đã bị gián đoạn."));
  });
}
export const listCached = async (owner) => (await transaction("readonly", (store) => store.index("owner").getAll(owner))).map((value) => value.item);
export const getCached = async (owner, id) => (await transaction("readonly", (store) => store.get([owner, id])))?.item;
export const putCached = (owner, item) => transaction("readwrite", (store) => store.put({ owner, id: item.id, item }));
