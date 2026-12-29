(function () {
  if (!window.AndroidBackup) return;
  let folderResolve = null;
  window.__tcFolderSelected = function (ok) {
    if (folderResolve) {
      const resolve = folderResolve;
      folderResolve = null;
      if (ok) resolve(new TcDirectoryHandle());
      else resolve(null);
    }
  };
  function chooseFolder() {
    return new Promise(function (resolve) {
      folderResolve = resolve;
      AndroidBackup.selectFolder();
    });
  }
  function toBase64(value) {
    const bytes = new TextEncoder().encode(String(value));
    let binary = "";
    for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
    return btoa(binary);
  }
  function fromBase64(value) {
    if (!value) return "";
    const binary = atob(value);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
    return new TextDecoder("utf-8").decode(bytes);
  }
  class TcWritable {
    constructor(name) { this.name = name; this.value = ""; }
    async write(data) {
      if (typeof data === "string") this.value = data;
      else if (data instanceof Blob) this.value = await data.text();
      else if (data && data.data !== undefined) this.value = String(data.data);
      else this.value = String(data);
    }
    async close() {
      const result = AndroidBackup.writeFile(this.name, toBase64(this.value));
      if (result !== "OK") throw new Error(result || "Yedek dosyası kaydedilemedi.");
    }
    async abort() {}
  }
  class TcFileHandle {
    constructor(name) { this.name = name; this.kind = "file"; }
    async createWritable() { return new TcWritable(this.name); }
    async getFile() {
      const data = AndroidBackup.readFile(this.name);
      if (!data) throw new Error("Dosya bulunamadı: " + this.name);
      return new File([fromBase64(data)], this.name, { type: "application/json" });
    }
    async isSameEntry(other) { return !!other && other.name === this.name; }
  }
  class TcDirectoryHandle {
    constructor() { this.kind = "directory"; this.name = AndroidBackup.getFolderName() || "Yedekleme"; }
    async getFileHandle(name, options) {
      const safe = String(name || "yedek.json");
      if (!options || !options.create) {
        if (!AndroidBackup.readFile(safe)) throw new Error("Dosya bulunamadı: " + safe);
      }
      return new TcFileHandle(safe);
    }
    async getDirectoryHandle() { throw new Error("Alt klasör desteği bulunmuyor."); }
    async removeEntry(name) { if (!AndroidBackup.deleteFile(String(name))) throw new Error("Dosya silinemedi."); }
    async queryPermission() { return "granted"; }
    async requestPermission() { return "granted"; }
    async *values() {
      const list = JSON.parse(AndroidBackup.listFiles() || "[]");
      for (const name of list) yield new TcFileHandle(name);
    }
    async *keys() { for await (const entry of this.values()) yield entry.name; }
    async *entries() { for await (const entry of this.values()) yield [entry.name, entry]; }
    async isSameEntry(other) { return !!other && other.name === this.name; }
  }
  window.showDirectoryPicker = async function () {
    if (!AndroidBackup.hasFolder()) {
      const selected = await chooseFolder();
      if (!selected) throw new DOMException("Klasör seçimi iptal edildi.", "AbortError");
      return selected;
    }
    return new TcDirectoryHandle();
  };
  window.showSaveFilePicker = async function (options) {
    const dir = await window.showDirectoryPicker();
    return dir.getFileHandle((options && options.suggestedName) || "yedek.json", { create: true });
  };
  window.TunaCanBackup = {
    selectFolder: chooseFolder,
    hasFolder: function () { return AndroidBackup.hasFolder(); },
    saveText: function (name, text) {
      const result = AndroidBackup.writeFile(name, toBase64(text));
      if (result !== "OK") throw new Error(result || "Yedek kaydedilemedi.");
      return true;
    },
    readText: function (name) { return fromBase64(AndroidBackup.readFile(name)); },
    listFiles: function () { return JSON.parse(AndroidBackup.listFiles() || "[]"); }
  };
})();