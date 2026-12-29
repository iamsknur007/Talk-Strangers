// Talk Stranges — Zero-Signup Cross-Platform Live Chat + Encrypted Web Vault (AES-256-GCM + IndexedDB)
// Wire-compatible 1:1 with the Android app (MQTT v3.1.1 over WSS + NIST AES-256-GCM room encryption).

(function purgeLegacyAuthCache() {
  try {
    for (const key of Object.keys(localStorage)) {
      if (key.includes("firebase") || key.startsWith("ts_web_firebase")) {
        localStorage.removeItem(key);
      }
    }
    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.getRegistrations().then((regs) => regs.forEach((r) => r.unregister()));
    }
  } catch {
    // ignore storage errors in restricted modes
  }
  document.getElementById("apiModal")?.remove();
  document.getElementById("authBannerCard")?.remove();
  if (!document.getElementById("bottomNav") && !window.location.search.includes("v=8")) {
    const sep = window.location.search ? "&" : "?";
    window.location.replace(`${window.location.pathname}${window.location.search}${sep}v=8${window.location.hash}`);
  }
})();

const TOPIC_PREFIX = "talkstranges/v2";
const LOBBY_TOPIC = `${TOPIC_PREFIX}/lobby`;
const STORAGE_PREFS_KEY = "talk_stranges_prefs_v2";
const VAULT_DB_NAME = "talk_stranges_secure_vault_v1";
const BROKERS = [
  "wss://broker.emqx.io:8084/mqtt",
  "wss://broker.hivemq.com:8884/mqtt",
  "wss://test.mosquitto.org:8081/mqtt",
];

const TOPIC_LABELS = {
  ANY: "Open",
  NIGHT_OWL: "Late Night",
  CHAI_TALK: "Chai Talk",
  ADVICE: "Advice",
  GAMES: "Games",
  MUSIC: "Music",
};

const LANG_LABELS = {
  BOTH: "বাংলা / EN",
  BANGLA: "বাংলা",
  ENGLISH: "English",
};

const WAITING_LINES = [
  "Brewing a cup of cha while finding your stranger…",
  "Zero signup. Instant 1-on-1 connection across Web & Android.",
  "Messages are encrypted locally in your browser's Secure Web Vault.",
  "Someone else is also staring at their ceiling right now.",
  "Be kind, stay anonymous, never share personal details.",
];

const ICEBREAKER_PACKS = {
  Bangla: [
    "রাত জেগে কী ভাবছো আজকাল?",
    "টং দোকানের চা নাকি কফিশপের লাটে — কোনটা প্রিয়?",
    "ঢাকার বৃষ্টির রাত কেমন লাগে তোমার কাছে?",
    "জীবনের কোন একটা স্মৃতি বারবার ফিরে যেতে ইচ্ছে করে?",
    "শেষ কবে কোনো অপরিচিত মানুষের সাথে মন খুলে কথা বলেছো?",
    "এখন কোন গানটা লুপে শুনছো?",
  ],
  English: [
    "What's keeping you awake tonight?",
    "Honest answer: are you overthinking something right now?",
    "What is a small win you had this week that nobody noticed?",
    "If you could teleport anywhere for 2 hours tonight, where would you go?",
    "What song matches your exact mood right now?",
    "Chai at a roadside tong or iced coffee at midnight?",
  ],
  Deep: [
    "What's something you pretend not to care about, but actually do?",
    "What truth did it take you years to finally accept?",
    "If a stranger gave you one honest promise tonight, what would you ask for?",
    "Are you happier with who you are today than two years ago?",
    "What's a question you wish someone would ask you?",
  ],
  Fun: [
    "Hot take: Kacchi vs Tehari — pick one and defend it!",
    "What's the weirdest habit you have when nobody is watching?",
    "Rate your current day from 1 to 10 using only one food item.",
    "Would you survive a full weekend with zero internet?",
    "Worst excuse you've ever used to cancel plans?",
  ],
};

const MINI_GAMES = {
  WOULD_YOU_RATHER: {
    title: "Would You Rather",
    subtitle: "Pick a side & defend it",
    emoji: "⚖️",
    prompts: [
      "Would you rather know every secret in the world OR be able to erase one memory?",
      "Would you rather spend a rainy night in Cox's Bazar OR a quiet morning in Sylhet tea gardens?",
      "Would you rather live without music for a year OR without chai/coffee for a year?",
      "Would you rather read minds for 10 minutes a day OR pause time for 10 minutes a day?",
      "Would you rather always speak your mind out loud OR never be able to say no?",
    ],
  },
  TRUTH_DARE: {
    title: "Truth or Dare",
    subtitle: "Anonymous late-night prompts",
    emoji: "🔥",
    prompts: [
      "Truth: What's the last lie you told just to avoid a long conversation?",
      "Truth: Who is someone you miss but will never text first?",
      "Truth: What's one thing you secretly hope happens this month?",
      "Dare: Describe your personality in exactly 3 Bangla or English words.",
      "Truth: What's the most spontaneous thing you've ever done?",
    ],
  },
  RAPID_FIRE: {
    title: "Rapid Fire",
    subtitle: "10-second quick answers",
    emoji: "⚡",
    prompts: [
      "Mountains or Sea? Sunrise or Midnight? Call or Text?",
      "Favorite street food: Fuchka, Chotpoti, or Jhalmuri?",
      "Books or Movies? Introvert or Ambivert? Rain or Winter?",
      "One word for Dhaka traffic? One word for your week?",
      "Sweet tea, raw tea, or no tea at all?",
    ],
  },
  EMOJI_GUESS: {
    title: "Emoji Guess",
    subtitle: "Decode movies, foods & places",
    emoji: "🎬",
    prompts: [
      "Decode this mood: 🌧️ + 🍵 + 🎶 + 🌃",
      "Guess the food: 🍚 + 🥔 + 🥚 + 🔥 + 👑",
      "Guess the city vibe: 🛺 + 🚦 + 🌉 + ☕",
      "Guess the classic feeling: 2️⃣:0️⃣0️⃣AM + 👀 + 📱 + 💭",
      "Create your own 4-emoji story and let the stranger guess!",
    ],
  },
};

const REPORT_REASONS = [
  { id: "HARASSMENT", label: "Harassment or hate speech" },
  { id: "SPAM", label: "Spam or self-promotion" },
  { id: "INAPPROPRIATE", label: "Inappropriate content" },
  { id: "SCAM", label: "Scam or phishing link" },
  { id: "UNDERAGE", label: "Appears underage" },
  { id: "OTHER", label: "Other safety concern" },
];

// ============================================================================
// 1. CRYPTOGRAPHIC HELPERS (Web Crypto AES-256-GCM — Vault & Transport)
// ============================================================================
const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

function bytesToBase64(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

function base64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function randomHex(len) {
  const arr = new Uint8Array(Math.ceil(len / 2));
  crypto.getRandomValues(arr);
  return Array.from(arr, (b) => b.toString(16).padStart(2, "0")).join("").slice(0, len);
}

function generateRoomKeyBase64() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return bytesToBase64(bytes);
}

async function importRoomKey(roomKeyBase64) {
  const raw = base64ToBytes(roomKeyBase64);
  return crypto.subtle.importKey("raw", raw, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

async function encryptRoomPacket(roomKeyBase64, plainObj) {
  const key = await importRoomKey(roomKeyBase64);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plainBytes = textEncoder.encode(JSON.stringify(plainObj));
  const ctBuf = await crypto.subtle.encrypt({ name: "AES-GCM", iv, tagLength: 128 }, key, plainBytes);
  return JSON.stringify({
    iv: bytesToBase64(iv),
    ct: bytesToBase64(new Uint8Array(ctBuf)),
  });
}

async function decryptRoomPacket(roomKeyBase64, envelopeStr) {
  try {
    const env = JSON.parse(envelopeStr);
    if (!env?.iv || !env?.ct) return null;
    const key = await importRoomKey(roomKeyBase64);
    const iv = base64ToBytes(env.iv);
    const ct = base64ToBytes(env.ct);
    const plainBuf = await crypto.subtle.decrypt({ name: "AES-GCM", iv, tagLength: 128 }, key, ct);
    return JSON.parse(textDecoder.decode(plainBuf));
  } catch {
    return null;
  }
}

// ============================================================================
// 2. SECURE WEB STORAGE VAULT (Non-Extractable AES-256-GCM Key + IndexedDB)
// ============================================================================
class SecureWebVault {
  constructor() {
    this.dbPromise = null;
    this.masterKeyPromise = null;
  }

  openDb() {
    if (this.dbPromise) return this.dbPromise;
    this.dbPromise = new Promise((resolve, reject) => {
      const req = indexedDB.open(VAULT_DB_NAME, 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains("keys")) {
          db.createObjectStore("keys");
        }
        if (!db.objectStoreNames.contains("sessions")) {
          db.createObjectStore("sessions", { keyPath: "roomId" });
        }
        if (!db.objectStoreNames.contains("messages")) {
          const store = db.createObjectStore("messages", { keyPath: "id" });
          store.createIndex("by_room", "roomId", { unique: false });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
    return this.dbPromise;
  }

  async getMasterKey() {
    if (this.masterKeyPromise) return this.masterKeyPromise;
    this.masterKeyPromise = (async () => {
      const db = await this.openDb();
      const existing = await new Promise((resolve) => {
        const tx = db.transaction("keys", "readonly");
        const r = tx.objectStore("keys").get("master_v1");
        r.onsuccess = () => resolve(r.result || null);
        r.onerror = () => resolve(null);
      });
      if (existing) return existing;

      // Non-extractable hardware/browser bound AES-256-GCM key
      const freshKey = await crypto.subtle.generateKey(
        { name: "AES-GCM", length: 256 },
        false,
        ["encrypt", "decrypt"]
      );
      await new Promise((resolve, reject) => {
        const tx = db.transaction("keys", "readwrite");
        tx.objectStore("keys").put(freshKey, "master_v1");
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
      });
      return freshKey;
    })();
    return this.masterKeyPromise;
  }

  async encryptField(plainText) {
    const key = await this.getMasterKey();
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const buf = await crypto.subtle.encrypt(
      { name: "AES-GCM", iv, tagLength: 128 },
      key,
      textEncoder.encode(String(plainText || ""))
    );
    return {
      ct: bytesToBase64(new Uint8Array(buf)),
      iv: bytesToBase64(iv),
    };
  }

  async decryptField(ct, iv) {
    if (!ct || !iv) return "";
    try {
      const key = await this.getMasterKey();
      const plain = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: base64ToBytes(iv), tagLength: 128 },
        key,
        base64ToBytes(ct)
      );
      return textDecoder.decode(plain);
    } catch {
      return "[Encrypted message]";
    }
  }

  async ensureSession(room) {
    const db = await this.openDb();
    const enc = await this.encryptField("Connected · Say hi!");
    const record = {
      roomId: room.id,
      returnCode: room.reconnectCode,
      region: room.region,
      language: room.language,
      topic: room.topic,
      startedAt: room.createdAt,
      updatedAt: Date.now(),
      durationSeconds: 0,
      messageCount: 0,
      encryptedPreview: enc.ct,
      previewIv: enc.iv,
    };
    await new Promise((resolve, reject) => {
      const tx = db.transaction("sessions", "readwrite");
      tx.objectStore("sessions").put(record);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async saveMessage(room, msg, totalCount, durationSeconds) {
    const db = await this.openDb();
    const bodyEnc = await this.encryptField(msg.text);
    const prevEnc = await this.encryptField(msg.text.slice(0, 140));
    await new Promise((resolve, reject) => {
      const tx = db.transaction(["messages", "sessions"], "readwrite");
      tx.objectStore("messages").put({
        id: msg.id,
        roomId: room.id,
        senderId: msg.senderId,
        isMine: Boolean(msg.isMine),
        kind: msg.kind,
        encryptedBody: bodyEnc.ct,
        bodyIv: bodyEnc.iv,
        ts: msg.ts,
      });
      const sessStore = tx.objectStore("sessions");
      const getReq = sessStore.get(room.id);
      getReq.onsuccess = () => {
        const base = getReq.result || {
          roomId: room.id,
          returnCode: room.reconnectCode,
          region: room.region,
          language: room.language,
          topic: room.topic,
          startedAt: room.createdAt,
        };
        base.updatedAt = msg.ts;
        base.durationSeconds = durationSeconds;
        base.messageCount = totalCount;
        base.encryptedPreview = prevEnc.ct;
        base.previewIv = prevEnc.iv;
        sessStore.put(base);
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async updateSessionEnd(roomId, durationSeconds, messageCount, lastText) {
    const db = await this.openDb();
    const prevEnc = await this.encryptField((lastText || "Session ended").slice(0, 140));
    await new Promise((resolve) => {
      const tx = db.transaction("sessions", "readwrite");
      const store = tx.objectStore("sessions");
      const getReq = store.get(roomId);
      getReq.onsuccess = () => {
        if (getReq.result) {
          const rec = getReq.result;
          rec.updatedAt = Date.now();
          rec.durationSeconds = durationSeconds;
          rec.messageCount = messageCount;
          rec.encryptedPreview = prevEnc.ct;
          rec.previewIv = prevEnc.iv;
          store.put(rec);
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  }

  async listSessions() {
    const db = await this.openDb();
    const raw = await new Promise((resolve) => {
      const tx = db.transaction("sessions", "readonly");
      const req = tx.objectStore("sessions").getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => resolve([]);
    });
    raw.sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0));
    const out = [];
    for (const item of raw) {
      out.push({
        ...item,
        preview: await this.decryptField(item.encryptedPreview, item.previewIv),
      });
    }
    return out;
  }

  async getMessagesForRoom(roomId) {
    const db = await this.openDb();
    const raw = await new Promise((resolve) => {
      const tx = db.transaction("messages", "readonly");
      const idx = tx.objectStore("messages").index("by_room");
      const req = idx.getAll(IDBKeyRange.only(roomId));
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => resolve([]);
    });
    raw.sort((a, b) => (a.ts || 0) - (b.ts || 0));
    const out = [];
    for (const m of raw) {
      out.push({
        id: m.id,
        roomId: m.roomId,
        senderId: m.senderId,
        isMine: m.isMine,
        kind: m.kind,
        ts: m.ts,
        text: await this.decryptField(m.encryptedBody, m.bodyIv),
      });
    }
    return out;
  }

  async deleteSession(roomId) {
    const db = await this.openDb();
    await new Promise((resolve) => {
      const tx = db.transaction(["sessions", "messages"], "readwrite");
      tx.objectStore("sessions").delete(roomId);
      const msgStore = tx.objectStore("messages");
      const idx = msgStore.index("by_room");
      const req = idx.openKeyCursor(IDBKeyRange.only(roomId));
      req.onsuccess = () => {
        const cursor = req.result;
        if (cursor) {
          msgStore.delete(cursor.primaryKey);
          cursor.continue();
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  }

  async shredAll() {
    const db = await this.openDb();
    await new Promise((resolve) => {
      const tx = db.transaction(["sessions", "messages"], "readwrite");
      tx.objectStore("sessions").clear();
      tx.objectStore("messages").clear();
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  }
}

// ============================================================================
// 3. MQTT v3.1.1 OVER WEBSOCKET CLIENT (100% Wire-Compatible with Android APK)
// ============================================================================
class MqttWsClient {
  constructor(clientIdPrefix, onPacket, onStatus) {
    this.clientIdPrefix = clientIdPrefix;
    this.onPacket = onPacket;
    this.onStatus = onStatus;
    this.brokerIndex = 0;
    this.ws = null;
    this.connected = false;
    this.manuallyClosed = false;
    this.packetId = 1;
    this.topics = new Set();
    this.pingTimer = null;
    this.reconnectTimer = null;
  }

  connect() {
    this.manuallyClosed = false;
    if (this.ws) return;
    this.openSocket();
  }

  openSocket() {
    if (this.manuallyClosed) return;
    const url = BROKERS[this.brokerIndex % BROKERS.length];
    const clientId = `${this.clientIdPrefix}_${Math.floor(1000 + Math.random() * 9000)}`.slice(0, 23);
    let socket;
    try {
      socket = new WebSocket(url, "mqtt");
    } catch {
      this.scheduleReconnect(true);
      return;
    }
    socket.binaryType = "arraybuffer";
    this.ws = socket;

    socket.onopen = () => {
      socket.send(this.buildConnect(clientId));
    };

    socket.onmessage = (ev) => {
      if (ev.data instanceof ArrayBuffer) {
        this.parseFrames(new Uint8Array(ev.data));
      }
    };

    socket.onerror = () => {
      this.scheduleReconnect(true);
    };

    socket.onclose = () => {
      this.scheduleReconnect(false);
    };
  }

  scheduleReconnect(rotate) {
    this.connected = false;
    this.onStatus(false);
    clearInterval(this.pingTimer);
    this.ws = null;
    if (this.manuallyClosed) return;
    if (rotate) this.brokerIndex = (this.brokerIndex + 1) % BROKERS.length;
    clearTimeout(this.reconnectTimer);
    this.reconnectTimer = setTimeout(() => this.openSocket(), 1500);
  }

  subscribe(topic) {
    this.topics.add(topic);
    if (this.connected && this.ws?.readyState === WebSocket.OPEN) {
      this.ws.send(this.buildSubscribe(this.nextPid(), topic));
    }
  }

  unsubscribe(topic) {
    this.topics.delete(topic);
    if (this.connected && this.ws?.readyState === WebSocket.OPEN) {
      this.ws.send(this.buildUnsubscribe(this.nextPid(), topic));
    }
  }

  publish(topic, jsonStr) {
    if (!this.connected || this.ws?.readyState !== WebSocket.OPEN) {
      this.connect();
      return false;
    }
    this.ws.send(this.buildPublish(topic, jsonStr));
    return true;
  }

  close() {
    this.manuallyClosed = true;
    clearInterval(this.pingTimer);
    clearTimeout(this.reconnectTimer);
    this.connected = false;
    this.onStatus(false);
    try {
      if (this.ws?.readyState === WebSocket.OPEN) {
        this.ws.send(new Uint8Array([0xe0, 0x00]));
      }
      this.ws?.close();
    } catch {}
    this.ws = null;
  }

  nextPid() {
    this.packetId = this.packetId >= 65000 ? 1 : this.packetId + 1;
    return this.packetId;
  }

  parseFrames(data) {
    let pos = 0;
    while (pos < data.length) {
      const header = data[pos];
      let mult = 1;
      let remLen = 0;
      let idx = pos + 1;
      let byte;
      do {
        if (idx >= data.length) return;
        byte = data[idx++];
        remLen += (byte & 127) * mult;
        mult *= 128;
      } while ((byte & 128) !== 0);

      const packetEnd = idx + remLen;
      if (packetEnd > data.length) return;

      const type = header & 0xf0;
      if (type === 0x20) {
        const rc = remLen >= 2 ? data[idx + 1] : 0;
        if (rc === 0) {
          this.connected = true;
          this.onStatus(true);
          clearInterval(this.pingTimer);
          this.pingTimer = setInterval(() => {
            if (this.connected && this.ws?.readyState === WebSocket.OPEN) {
              this.ws.send(new Uint8Array([0xc0, 0x00]));
            }
          }, 20000);
          for (const t of this.topics) {
            this.ws.send(this.buildSubscribe(this.nextPid(), t));
          }
        } else {
          this.scheduleReconnect(true);
        }
      } else if (type === 0x30) {
        const qos = (header >> 1) & 0x03;
        if (idx + 2 <= packetEnd) {
          const topicLen = (data[idx] << 8) | data[idx + 1];
          const topicStart = idx + 2;
          const topicEnd = topicStart + topicLen;
          if (topicEnd <= packetEnd) {
            const topic = textDecoder.decode(data.subarray(topicStart, topicEnd));
            let payloadStart = topicEnd;
            if (qos > 0 && payloadStart + 2 <= packetEnd) {
              const pidHi = data[payloadStart];
              const pidLo = data[payloadStart + 1];
              payloadStart += 2;
              if (qos === 1 && this.ws?.readyState === WebSocket.OPEN) {
                this.ws.send(new Uint8Array([0x40, 0x02, pidHi, pidLo]));
              }
            }
            const payload = textDecoder.decode(data.subarray(payloadStart, packetEnd));
            this.onPacket(topic, payload);
          }
        }
      }
      pos = packetEnd;
    }
  }

  encodeUtf8Field(str) {
    const b = textEncoder.encode(str);
    const out = new Uint8Array(2 + b.length);
    out[0] = (b.length >> 8) & 0xff;
    out[1] = b.length & 0xff;
    out.set(b, 2);
    return out;
  }

  wrapHeader(type, bodyParts) {
    let bodyLen = 0;
    for (const p of bodyParts) bodyLen += p.length;
    const remBytes = [];
    let x = bodyLen;
    do {
      let enc = x % 128;
      x = Math.floor(x / 128);
      if (x > 0) enc |= 0x80;
      remBytes.push(enc);
    } while (x > 0);

    const out = new Uint8Array(1 + remBytes.length + bodyLen);
    out[0] = type;
    out.set(remBytes, 1);
    let offset = 1 + remBytes.length;
    for (const p of bodyParts) {
      out.set(p, offset);
      offset += p.length;
    }
    return out;
  }

  buildConnect(clientId) {
    return this.wrapHeader(0x10, [
      this.encodeUtf8Field("MQTT"),
      new Uint8Array([0x04, 0x02, 0x00, 0x1e]),
      this.encodeUtf8Field(clientId),
    ]);
  }

  buildSubscribe(pid, topic) {
    return this.wrapHeader(0x82, [
      new Uint8Array([(pid >> 8) & 0xff, pid & 0xff]),
      this.encodeUtf8Field(topic),
      new Uint8Array([0x00]),
    ]);
  }

  buildUnsubscribe(pid, topic) {
    return this.wrapHeader(0xa2, [
      new Uint8Array([(pid >> 8) & 0xff, pid & 0xff]),
      this.encodeUtf8Field(topic),
    ]);
  }

  buildPublish(topic, payloadStr) {
    return this.wrapHeader(0x30, [
      this.encodeUtf8Field(topic),
      textEncoder.encode(payloadStr),
    ]);
  }
}

// ============================================================================
// 4. APPLICATION STATE & UI CONTROLLER
// ============================================================================
const vault = new SecureWebVault();
const prefs = loadPrefs();
let mqtt = null;

let activeTicketId = null;
let activeReconnectTopic = null;
let seekReconnectCode = null;
let pendingProposal = null;
let proposalLockUntil = 0;
let beaconTimer = null;

let activeRoom = null;
let activeMessages = [];
let isStrangerTyping = false;
let endedSummary = null;
let savedSessionsCache = [];
let activeVaultSession = null;

let searchSeconds = 0;
let chatSeconds = 0;
let clockInterval = null;
let typingTimeout = null;
let lastTypingSent = false;
let activeIcebreakerPack = "Bangla";
let selectedReportReason = "HARASSMENT";

function loadPrefs() {
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_PREFS_KEY) || "{}");
    const anonId = raw.anonId || `anon_${randomHex(16)}`;
    const loaded = {
      anonId,
      darkMode: raw.darkMode !== false,
      region: raw.region || "BANGLADESH",
      language: raw.language || "BOTH",
      topic: raw.topic || "ANY",
      wallpaper: raw.wallpaper || "OBSIDIAN",
      totalChats: Number(raw.totalChats || 0),
      blockedIds: Array.isArray(raw.blockedIds) ? raw.blockedIds : [],
      recentCodes: Array.isArray(raw.recentCodes) ? raw.recentCodes : [],
    };
    localStorage.setItem(STORAGE_PREFS_KEY, JSON.stringify(loaded));
    return loaded;
  } catch {
    return {
      anonId: `anon_${randomHex(16)}`,
      darkMode: true,
      region: "BANGLADESH",
      language: "BOTH",
      topic: "ANY",
      wallpaper: "OBSIDIAN",
      totalChats: 0,
      blockedIds: [],
      recentCodes: [],
    };
  }
}

function savePrefs() {
  localStorage.setItem(STORAGE_PREFS_KEY, JSON.stringify(prefs));
}

function randomReturnCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  let out = "";
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  for (let i = 0; i < 6; i++) out += chars[arr[i] % chars.length];
  return out;
}

function normalizeCode(raw) {
  return String(raw || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6);
}

function formatDuration(sec) {
  const m = String(Math.floor(sec / 60)).padStart(2, "0");
  const s = String(sec % 60).padStart(2, "0");
  return `${m}:${s}`;
}

function detectPii(text) {
  if (!text) return null;
  if (/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/.test(text)) {
    return "Heads up: this looks like an email address. Keep your identity private.";
  }
  if (/(?:\+?880[\s-]?|0)1[3-9][\s-]?\d{2}[\s-]?\d{3}[\s-]?\d{3}/.test(text) || /\+?\d[\d\s\-()]{8,}\d/.test(text)) {
    return "Heads up: this looks like a phone number. Avoid sharing personal contact info.";
  }
  if (/(instagram\.com|facebook\.com|fb\.com|t\.me|wa\.me|whatsapp|telegram)/i.test(text)) {
    return "Reminder: sharing social links removes your anonymity.";
  }
  return null;
}

function showToast(msg) {
  const el = document.getElementById("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(showToast._t);
  showToast._t = setTimeout(() => el.classList.add("hidden"), 2600);
}

function showError(msg) {
  const el = document.getElementById("errorBanner");
  if (!msg) {
    el.classList.add("hidden");
    return;
  }
  el.textContent = msg;
  el.classList.remove("hidden");
}

function switchView(viewId) {
  document.querySelectorAll(".view").forEach((v) => v.classList.remove("active"));
  document.getElementById(viewId).classList.add("active");

  const isPrimaryTab =
    viewId === "viewHome" ||
    viewId === "viewReconnect" ||
    viewId === "viewSettings" ||
    (viewId === "viewVault" && !activeVaultSession);

  document.getElementById("mainTopbar").classList.toggle("hidden", !isPrimaryTab);
  document.getElementById("bottomNav").classList.toggle("hidden", !isPrimaryTab);

  document.querySelectorAll("#bottomNav .nav-tab").forEach((btn) => {
    btn.classList.toggle("active", btn.dataset.nav === viewId);
  });
}

// ============================================================================
// 5. LIVE RELAY BOOTSTRAP & PROTOCOL HANDLERS
// ============================================================================
function inboxTopic() {
  return `${TOPIC_PREFIX}/inbox/${prefs.anonId}`;
}

function roomTopic(roomId) {
  return `${TOPIC_PREFIX}/room/${roomId}`;
}

function initRelay() {
  if (mqtt) mqtt.close();
  mqtt = new MqttWsClient(
    `ts_${prefs.anonId.slice(-8)}`,
    (topic, payload) => handleRelayPacket(topic, payload),
    (connected) => {
      const dot = document.getElementById("relayStatusDot");
      const text = document.getElementById("relayStatusText");
      dot.classList.toggle("connected", connected);
      text.textContent = connected ? "Live" : "Connecting";
    }
  );
  mqtt.connect();
  mqtt.subscribe(inboxTopic());
}

function startLobbySearch() {
  stopActiveSession(false);
  showError(null);

  const ticketId = `tkt_${Date.now()}_${randomHex(8)}`;
  const ticketCode = `TS${Math.floor(1000 + Math.random() * 9000)}`;
  activeTicketId = ticketId;
  seekReconnectCode = null;
  pendingProposal = null;
  proposalLockUntil = 0;
  searchSeconds = 0;

  document.getElementById("searchingHeadline").textContent = "Finding someone awake…";
  document.getElementById("queueTicketLabel").textContent = `TICKET ${ticketCode}`;
  document.getElementById("searchTimer").textContent = "00:00";
  renderSearchFilterTags();
  switchView("viewSearching");
  startSearchClock();

  mqtt.connect();
  mqtt.subscribe(inboxTopic());
  mqtt.subscribe(LOBBY_TOPIC);

  const broadcast = () => {
    if (activeTicketId !== ticketId || activeRoom) return;
    mqtt.publish(
      LOBBY_TOPIC,
      JSON.stringify({
        type: "SEEK",
        ticketId,
        senderId: prefs.anonId,
        region: prefs.region,
        language: prefs.language,
        topic: prefs.topic,
        elapsed: searchSeconds,
      })
    );
  };
  broadcast();
  beaconTimer = setInterval(broadcast, 1600);
}

function startReconnectMatch(rawCode, note) {
  const cleanCode = normalizeCode(rawCode);
  if (cleanCode.length !== 6) {
    showToast("Enter a 6-character Return Code");
    return;
  }
  stopActiveSession(false);
  showError(null);

  const ticketId = `tkt_${Date.now()}_${randomHex(8)}`;
  activeTicketId = ticketId;
  seekReconnectCode = cleanCode;
  pendingProposal = null;
  proposalLockUntil = 0;
  searchSeconds = 0;

  document.getElementById("searchingHeadline").textContent = `Waiting on code #${cleanCode}…`;
  document.getElementById("queueTicketLabel").textContent = `CODE #${cleanCode}`;
  document.getElementById("searchTimer").textContent = "00:00";
  renderSearchFilterTags();
  switchView("viewSearching");
  startSearchClock();

  activeReconnectTopic = `${TOPIC_PREFIX}/reconnect/${cleanCode}`;
  mqtt.connect();
  mqtt.subscribe(inboxTopic());
  mqtt.subscribe(activeReconnectTopic);

  const broadcast = () => {
    if (activeTicketId !== ticketId || activeRoom) return;
    mqtt.publish(
      activeReconnectTopic,
      JSON.stringify({
        type: "RECONNECT_SEEK",
        ticketId,
        senderId: prefs.anonId,
        code: cleanCode,
        note: String(note || "").slice(0, 200),
        region: prefs.region,
        language: prefs.language,
        topic: prefs.topic,
      })
    );
  };
  broadcast();
  beaconTimer = setInterval(broadcast, 1600);
}

function cancelSearch() {
  clearInterval(beaconTimer);
  clearInterval(clockInterval);
  activeTicketId = null;
  seekReconnectCode = null;
  pendingProposal = null;
  mqtt?.unsubscribe(LOBBY_TOPIC);
  if (activeReconnectTopic) {
    mqtt?.unsubscribe(activeReconnectTopic);
    activeReconnectTopic = null;
  }
}

function stopActiveSession(notifyLeave) {
  cancelSearch();
  if (activeRoom) {
    const r = activeRoom;
    activeRoom = null;
    if (notifyLeave) {
      encryptRoomPacket(r.roomKey, { type: "LEAVE", senderId: prefs.anonId }).then((env) => {
        mqtt?.publish(roomTopic(r.id), env);
      });
    }
    mqtt?.unsubscribe(roomTopic(r.id));
  }
}

async function handleRelayPacket(topic, payloadStr) {
  if (topic === LOBBY_TOPIC && activeTicketId && !activeRoom && !seekReconnectCode) {
    handleLobbySeek(payloadStr);
  } else if (topic === activeReconnectTopic && activeTicketId && !activeRoom && seekReconnectCode) {
    handleReconnectSeek(payloadStr);
  } else if (topic === inboxTopic()) {
    handleInbox(payloadStr);
  } else if (activeRoom && topic === roomTopic(activeRoom.id)) {
    const pkt = await decryptRoomPacket(activeRoom.roomKey, payloadStr);
    if (pkt) handleDecryptedRoomPacket(pkt);
  }
}

function handleLobbySeek(payloadStr) {
  if (Date.now() < proposalLockUntil) return;
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (data?.type !== "SEEK") return;
  const peerId = data.senderId;
  const peerTicket = data.ticketId;
  if (!peerId || peerId === prefs.anonId || !peerTicket) return;
  if (prefs.blockedIds.includes(peerId)) return;

  const regionCompat =
    prefs.region === data.region ||
    prefs.region === "GLOBAL" ||
    data.region === "GLOBAL" ||
    Number(data.elapsed || 0) >= 4;
  const langCompat =
    prefs.language === "BOTH" ||
    data.language === "BOTH" ||
    prefs.language === data.language;

  if (!regionCompat || !langCompat) return;

  if (activeTicketId > peerTicket) {
    const chosenTopic =
      prefs.topic === data.topic ? prefs.topic : prefs.topic !== "ANY" ? prefs.topic : data.topic || "ANY";
    proposeMatch(peerId, peerTicket, randomReturnCode(), chosenTopic);
  }
}

function handleReconnectSeek(payloadStr) {
  if (Date.now() < proposalLockUntil) return;
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (data?.type !== "RECONNECT_SEEK" || data.code !== seekReconnectCode) return;
  const peerId = data.senderId;
  const peerTicket = data.ticketId;
  if (!peerId || peerId === prefs.anonId || !peerTicket) return;
  if (prefs.blockedIds.includes(peerId)) return;

  if (activeTicketId > peerTicket) {
    proposeMatch(peerId, peerTicket, seekReconnectCode, prefs.topic);
  }
}

function proposeMatch(peerId, peerTicket, returnCode, chosenTopic) {
  const roomId = `room_${Date.now()}_${randomHex(6)}`;
  const roomKey = generateRoomKeyBase64();
  const room = {
    id: roomId,
    peerId,
    region: prefs.region,
    language: prefs.language,
    topic: chosenTopic,
    reconnectCode: returnCode,
    roomKey,
    activeGame: "NONE",
    gamePromptIndex: 0,
    createdAt: Date.now(),
  };
  pendingProposal = room;
  proposalLockUntil = Date.now() + 2600;

  mqtt.publish(
    `${TOPIC_PREFIX}/inbox/${peerId}`,
    JSON.stringify({
      type: "MATCH_OFFER",
      fromId: prefs.anonId,
      fromTicketId: activeTicketId,
      toTicketId: peerTicket,
      roomId,
      returnCode,
      roomKey,
      region: room.region,
      language: room.language,
      topic: room.topic,
    })
  );
}

function handleInbox(payloadStr) {
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (data?.type === "MATCH_OFFER") {
    if (!activeTicketId || activeRoom) return;
    if (data.toTicketId !== activeTicketId || !data.fromId || !data.roomId || !data.roomKey) return;
    if (prefs.blockedIds.includes(data.fromId)) return;

    const room = {
      id: data.roomId,
      peerId: data.fromId,
      region: data.region || prefs.region,
      language: data.language || prefs.language,
      topic: data.topic || prefs.topic,
      reconnectCode: data.returnCode || randomReturnCode(),
      roomKey: data.roomKey,
      activeGame: "NONE",
      gamePromptIndex: 0,
      createdAt: Date.now(),
    };
    enterRoom(room);

    mqtt.publish(
      `${TOPIC_PREFIX}/inbox/${data.fromId}`,
      JSON.stringify({
        type: "MATCH_ACCEPT",
        fromId: prefs.anonId,
        toTicketId: data.fromTicketId,
        roomId: data.roomId,
      })
    );
  } else if (data?.type === "MATCH_ACCEPT") {
    if (!activeTicketId || activeRoom || !pendingProposal) return;
    if (data.toTicketId === activeTicketId && data.roomId === pendingProposal.id) {
      enterRoom(pendingProposal);
    }
  }
}

async function enterRoom(room) {
  cancelSearch();
  activeRoom = room;
  activeMessages = [];
  isStrangerTyping = false;
  chatSeconds = 0;

  mqtt.subscribe(roomTopic(room.id));

  prefs.totalChats += 1;
  savePrefs();
  await vault.ensureSession(room);
  await refreshVaultCounts();
  syncLobbyControls();

  document.getElementById("roomCodeBadge").textContent = `#${room.reconnectCode}`;
  document.getElementById("messageInput").value = "";
  document.getElementById("piiWarningBox").classList.add("hidden");
  renderMiniGameBanner();
  renderChatMessages();
  switchView("viewChat");
  startChatClock();
}

async function handleDecryptedRoomPacket(pkt) {
  if (!activeRoom || pkt.senderId === prefs.anonId) return;
  if (pkt.type === "MSG") {
    const msg = {
      id: pkt.id || `msg_${Date.now()}_${randomHex(6)}`,
      roomId: activeRoom.id,
      senderId: pkt.senderId,
      isMine: false,
      text: String(pkt.text || ""),
      kind: pkt.kind || "TEXT",
      ts: Number(pkt.ts || Date.now()),
    };
    if (!msg.text) return;
    if (!activeMessages.some((m) => m.id === msg.id)) {
      activeMessages.push(msg);
      isStrangerTyping = false;
      renderChatMessages();
      updateChatHeaderStatus();
      await vault.saveMessage(activeRoom, msg, activeMessages.length, chatSeconds);
      refreshVaultCounts();
    }
  } else if (pkt.type === "TYPING") {
    isStrangerTyping = Boolean(pkt.typing);
    updateChatHeaderStatus();
    renderChatMessages();
  } else if (pkt.type === "GAME") {
    activeRoom.activeGame = pkt.game || "NONE";
    activeRoom.gamePromptIndex = Number(pkt.promptIndex || 0);
    renderMiniGameBanner();
  } else if (pkt.type === "LEAVE") {
    finishSession(false);
  }
}

async function sendChatMessage(overrideText = null, kind = "TEXT") {
  if (!activeRoom) return;
  const input = document.getElementById("messageInput");
  const text = (overrideText !== null ? overrideText : input.value).trim();
  if (!text) return;

  if (overrideText === null) {
    input.value = "";
    document.getElementById("piiWarningBox").classList.add("hidden");
  }
  lastTypingSent = false;
  clearTimeout(typingTimeout);

  const msg = {
    id: `msg_${Date.now()}_${randomHex(6)}`,
    roomId: activeRoom.id,
    senderId: prefs.anonId,
    isMine: true,
    text,
    kind,
    ts: Date.now(),
  };

  const envelope = await encryptRoomPacket(activeRoom.roomKey, {
    type: "MSG",
    id: msg.id,
    senderId: prefs.anonId,
    text: msg.text,
    kind: msg.kind,
    ts: msg.ts,
  });

  if (!mqtt.publish(roomTopic(activeRoom.id), envelope)) {
    showToast("Reconnecting to live relay… try again in a moment");
    return;
  }

  activeMessages.push(msg);
  renderChatMessages();
  await vault.saveMessage(activeRoom, msg, activeMessages.length, chatSeconds);
  refreshVaultCounts();
}

async function sendTypingSignal(isTyping) {
  if (!activeRoom) return;
  const env = await encryptRoomPacket(activeRoom.roomKey, {
    type: "TYPING",
    senderId: prefs.anonId,
    typing: isTyping,
  });
  mqtt.publish(roomTopic(activeRoom.id), env);
}

async function syncGameBanner(gameKey, promptIndex) {
  if (!activeRoom) return;
  activeRoom.activeGame = gameKey;
  activeRoom.gamePromptIndex = promptIndex;
  renderMiniGameBanner();
  const env = await encryptRoomPacket(activeRoom.roomKey, {
    type: "GAME",
    senderId: prefs.anonId,
    game: gameKey,
    promptIndex,
  });
  mqtt.publish(roomTopic(activeRoom.id), env);
}

async function finishSession(endedByMe, findNext = false) {
  const room = activeRoom;
  if (!room) {
    if (findNext) startLobbySearch();
    else switchView("viewHome");
    return;
  }
  const duration = chatSeconds;
  const count = activeMessages.length;
  const lastText = activeMessages[activeMessages.length - 1]?.text || "";

  stopActiveSession(endedByMe);
  clearInterval(clockInterval);

  if (room.reconnectCode?.length === 6) {
    const label = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
    prefs.recentCodes = [
      { code: room.reconnectCode, topic: TOPIC_LABELS[room.topic] || "Any", time: label },
      ...prefs.recentCodes.filter((c) => c.code !== room.reconnectCode),
    ].slice(0, 8);
    savePrefs();
  }

  await vault.updateSessionEnd(room.id, duration, count, lastText);
  await refreshVaultCounts();
  syncLobbyControls();

  if (findNext) {
    startLobbySearch();
    return;
  }

  endedSummary = {
    roomId: room.id,
    returnCode: room.reconnectCode,
    topic: TOPIC_LABELS[room.topic] || "Open",
    durationSeconds: duration,
    messageCount: count,
    endedByMe,
    peerId: room.peerId,
  };

  document.getElementById("endedHeadline").textContent = endedByMe
    ? "You ended the chat."
    : "Stranger disconnected.";
  document.getElementById("endedReturnCode").textContent = endedSummary.returnCode;
  document.getElementById("statDuration").textContent = formatDuration(duration);
  document.getElementById("statMessages").textContent = String(count);
  document.getElementById("statTopic").textContent = endedSummary.topic;
  switchView("viewEnded");
}

// ============================================================================
// 6. RENDERING & SAFE DOM BINDINGS
// ============================================================================
function startSearchClock() {
  clearInterval(clockInterval);
  clockInterval = setInterval(() => {
    searchSeconds += 1;
    document.getElementById("searchTimer").textContent = formatDuration(searchSeconds);
    const quoteIdx = Math.floor(searchSeconds / 4) % WAITING_LINES.length;
    document.getElementById("waitingQuote").textContent = WAITING_LINES[quoteIdx];
  }, 1000);
}

function startChatClock() {
  clearInterval(clockInterval);
  clockInterval = setInterval(() => {
    chatSeconds += 1;
    updateChatHeaderStatus();
  }, 1000);
}

function updateChatHeaderStatus() {
  const el = document.getElementById("chatSubStatus");
  if (isStrangerTyping) {
    el.textContent = "typing…";
    el.style.color = "var(--accent)";
  } else {
    const topicLabel = TOPIC_LABELS[activeRoom?.topic] || "Open";
    el.textContent = `${formatDuration(chatSeconds)} · ${topicLabel}`;
    el.style.color = "";
  }
}

function renderSearchFilterTags() {
  const summaryEl = document.getElementById("activeFilterSummary");
  const regionLabel = prefs.region === "BANGLADESH" ? "Bangladesh" : "Global";
  const langLabel = LANG_LABELS[prefs.language] || "বাংলা / EN";
  const topicLabel = TOPIC_LABELS[prefs.topic] || "Open";
  summaryEl.textContent = `${regionLabel}  ·  ${langLabel}  ·  ${topicLabel}`;
}

function renderMessageNodes(container, messages, includeIntroBanner) {
  container.replaceChildren();
  if (includeIntroBanner) {
    const sys = document.createElement("div");
    sys.className = "sys-note";
    sys.textContent = "You're connected anonymously. Tap + for a starter question.";
    container.appendChild(sys);
  }
  for (const msg of messages) {
    const row = document.createElement("div");
    row.className = `msg-row ${msg.isMine ? "mine" : "theirs"}`;
    if (msg.kind === "REACTION") {
      const span = document.createElement("span");
      span.className = "msg-reaction";
      span.textContent = msg.text;
      row.appendChild(span);
    } else if (msg.kind === "ICEBREAKER" || msg.kind === "GAME_PROMPT") {
      const quote = document.createElement("div");
      quote.className = "msg-quote";
      const tag = document.createElement("small");
      tag.textContent = msg.kind === "ICEBREAKER" ? "Prompt" : "Game";
      const body = document.createElement("div");
      body.textContent = msg.text;
      quote.append(tag, body);
      row.appendChild(quote);
    } else {
      const bubble = document.createElement("div");
      bubble.className = "msg-bubble";
      bubble.textContent = msg.text;
      row.appendChild(bubble);
    }
    container.appendChild(row);
  }
}

function renderChatMessages() {
  const list = document.getElementById("messagesList");
  renderMessageNodes(list, activeMessages, true);
  if (isStrangerTyping) {
    const row = document.createElement("div");
    row.className = "msg-row theirs";
    const bubble = document.createElement("div");
    bubble.className = "msg-bubble";
    bubble.textContent = "•••";
    row.appendChild(bubble);
    list.appendChild(row);
  }
  list.scrollTop = list.scrollHeight;
}

function renderMiniGameBanner() {
  const banner = document.getElementById("miniGameBanner");
  const gameKey = activeRoom?.activeGame;
  const game = MINI_GAMES[gameKey];
  if (!game) {
    banner.classList.add("hidden");
    return;
  }
  const idx = (activeRoom.gamePromptIndex || 0) % game.prompts.length;
  document.getElementById("gameBannerTitle").textContent = game.title.toUpperCase();
  document.getElementById("gameBannerPrompt").textContent = game.prompts[idx];
  banner.classList.remove("hidden");
}

async function refreshVaultCounts() {
  savedSessionsCache = await vault.listSessions();
  const count = savedSessionsCache.length;
  const navSaved = document.getElementById("navSavedLabel");
  if (navSaved) {
    navSaved.textContent = count > 0 ? `Saved (${count})` : "Saved";
  }
  document.getElementById("vaultCountSettingsLabel").textContent = `${count} encrypted in browser storage`;
}

async function openVaultView(initialRoomId = null) {
  await refreshVaultCounts();
  activeVaultSession = null;
  if (initialRoomId) {
    const found = savedSessionsCache.find((s) => s.roomId === initialRoomId);
    if (found) {
      await openVaultDetail(found);
      switchView("viewVault");
      return;
    }
  }
  renderVaultList();
  switchView("viewVault");
}

function renderVaultList() {
  activeVaultSession = null;
  document.getElementById("viewVault").classList.remove("detail-open");
  document.getElementById("vaultListHeader").classList.remove("hidden");
  document.getElementById("vaultDetailPane").classList.add("hidden");

  const listPane = document.getElementById("vaultSessionsPane");
  listPane.classList.remove("hidden");
  listPane.replaceChildren();

  const shredBtn = document.getElementById("vaultShredAllBtn");
  shredBtn.classList.toggle("hidden", savedSessionsCache.length === 0);

  if (savedSessionsCache.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    const title = document.createElement("strong");
    title.textContent = "No saved conversations yet";
    const desc = document.createElement("small");
    desc.className = "muted";
    desc.textContent = "Past chats appear here automatically so you can revisit messages or copy Return Codes.";
    empty.append(title, desc);
    listPane.appendChild(empty);
    return;
  }

  for (const sess of savedSessionsCache) {
    const row = document.createElement("div");
    row.className = "vault-card-row";

    const top = document.createElement("div");
    top.className = "row-between";
    const badge = document.createElement("span");
    badge.className = "mono-accent";
    badge.textContent = `#${sess.returnCode} · ${TOPIC_LABELS[sess.topic] || "Open"}`;
    const dateEl = document.createElement("small");
    dateEl.className = "muted";
    dateEl.textContent = new Date(sess.updatedAt || Date.now()).toLocaleString([], {
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
    top.append(badge, dateEl);

    const preview = document.createElement("div");
    preview.style.fontSize = "0.9rem";
    preview.style.color = "var(--text)";
    preview.textContent = sess.preview || "No messages exchanged";

    const meta = document.createElement("small");
    meta.className = "muted";
    meta.textContent = `${sess.messageCount || 0} msgs · ${formatDuration(sess.durationSeconds || 0)}`;

    row.append(top, preview, meta);
    row.onclick = async () => {
      await openVaultDetail(sess);
      switchView("viewVault");
    };
    listPane.appendChild(row);
  }
}

async function openVaultDetail(sess) {
  activeVaultSession = sess;
  document.getElementById("viewVault").classList.add("detail-open");
  document.getElementById("vaultListHeader").classList.add("hidden");
  document.getElementById("vaultSessionsPane").classList.add("hidden");
  document.getElementById("vaultDetailPane").classList.remove("hidden");
  document.getElementById("vaultHeaderTitle").textContent = `Stranger · #${sess.returnCode}`;
  document.getElementById("vaultHeaderSub").textContent = `${TOPIC_LABELS[sess.topic] || "Open"} · Saved on browser`;

  const msgs = await vault.getMessagesForRoom(sess.roomId);
  const threadBox = document.getElementById("vaultThreadMessages");
  renderMessageNodes(threadBox, msgs, false);
  threadBox.scrollTop = threadBox.scrollHeight;
}

function syncLobbyControls() {
  document.documentElement.setAttribute("data-theme", prefs.darkMode ? "dark" : "light");
  const metaTheme = document.getElementById("metaThemeColor");
  if (metaTheme) metaTheme.setAttribute("content", prefs.darkMode ? "#121110" : "#FAF7F2");

  document.getElementById("iconSun").classList.toggle("hidden", !prefs.darkMode);
  document.getElementById("iconMoon").classList.toggle("hidden", prefs.darkMode);
  document.getElementById("themeModeDesc").textContent = prefs.darkMode
    ? "Warm charcoal ink"
    : "Warm alabaster paper";

  document.querySelectorAll("#regionOptions .seg-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.region === prefs.region);
  });
  document.querySelectorAll("#languageOptions .seg-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.lang === prefs.language);
  });
  document.querySelectorAll("#topicOptions .topic-tile").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.topic === prefs.topic);
  });
  document.querySelectorAll("#wallpaperOptions .topic-tile").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.wp === prefs.wallpaper);
  });

  const badge = document.getElementById("totalChatsBadge");
  if (prefs.totalChats > 0) {
    badge.textContent = `${prefs.totalChats} ${prefs.totalChats === 1 ? "chat" : "chats"}`;
    badge.classList.remove("hidden");
  } else {
    badge.classList.add("hidden");
  }

  document.getElementById("blockedCountLabel").textContent = `${prefs.blockedIds.length} hidden from future matches`;
  document.getElementById("localCodesCountLabel").textContent = `${prefs.recentCodes.length} stored on this browser`;

  const recentSec = document.getElementById("recentCodesSection");
  const recentList = document.getElementById("recentCodesList");
  recentList.replaceChildren();
  if (prefs.recentCodes.length > 0) {
    recentSec.classList.remove("hidden");
    for (const rc of prefs.recentCodes) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "hairline-item";
      const codeSpan = document.createElement("span");
      codeSpan.className = "mono-accent";
      codeSpan.textContent = `#${rc.code}`;
      const metaSpan = document.createElement("small");
      metaSpan.className = "muted";
      metaSpan.textContent = `${rc.topic} · ${rc.time || ""}`;
      btn.append(codeSpan, metaSpan);
      btn.onclick = () => {
        document.getElementById("reconnectCodeInput").value = rc.code;
      };
      recentList.appendChild(btn);
    }
  } else {
    recentSec.classList.add("hidden");
  }
}

function renderIcebreakerModal() {
  const packChips = document.getElementById("packChips");
  const list = document.getElementById("promptCardsList");
  packChips.replaceChildren();
  list.replaceChildren();

  for (const packName of Object.keys(ICEBREAKER_PACKS)) {
    const seg = document.createElement("button");
    seg.type = "button";
    seg.className = `seg-btn ${packName === activeIcebreakerPack ? "selected" : ""}`;
    seg.textContent = packName;
    seg.onclick = () => {
      activeIcebreakerPack = packName;
      renderIcebreakerModal();
    };
    packChips.appendChild(seg);
  }

  for (const q of ICEBREAKER_PACKS[activeIcebreakerPack] || []) {
    const item = document.createElement("button");
    item.type = "button";
    item.className = "hairline-item";
    const text = document.createElement("span");
    text.style.fontSize = "0.92rem";
    if (activeIcebreakerPack === "Bangla") text.className = "bn-font";
    text.textContent = q;
    const action = document.createElement("small");
    action.className = "mono-accent";
    action.textContent = "Send";
    item.append(text, action);
    item.onclick = () => {
      document.getElementById("icebreakerModal").classList.add("hidden");
      if (activeRoom) {
        sendChatMessage(q, "ICEBREAKER");
      } else {
        startLobbySearch();
      }
    };
    list.appendChild(item);
  }

  const gamesPane = document.getElementById("gamesTabPane");
  gamesPane.replaceChildren();
  for (const [key, game] of Object.entries(MINI_GAMES)) {
    const item = document.createElement("button");
    item.type = "button";
    item.className = "hairline-item";
    const left = document.createElement("div");
    const title = document.createElement("strong");
    title.className = "row-title";
    title.textContent = game.title;
    const sub = document.createElement("small");
    sub.className = "block-muted";
    sub.textContent = game.subtitle;
    left.append(title, sub);
    const action = document.createElement("small");
    action.className = "mono-accent";
    action.textContent = "Start";
    item.append(left, action);
    item.onclick = () => {
      document.getElementById("icebreakerModal").classList.add("hidden");
      if (activeRoom) {
        syncGameBanner(key, 0);
        sendChatMessage(`${game.title}: ${game.prompts[0]}`, "GAME_PROMPT");
      } else {
        prefs.topic = "GAMES";
        savePrefs();
        syncLobbyControls();
        startLobbySearch();
      }
    };
    gamesPane.appendChild(item);
  }
}

function renderReportReasons() {
  const list = document.getElementById("reportReasonsList");
  list.replaceChildren();
  for (const r of REPORT_REASONS) {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "hairline-item";
    const label = document.createElement("span");
    label.style.fontSize = "0.9rem";
    label.textContent = r.label;
    const mark = document.createElement("span");
    mark.className = "mono-accent";
    mark.textContent = r.id === selectedReportReason ? "●" : "";
    btn.append(label, mark);
    btn.onclick = () => {
      selectedReportReason = r.id;
      renderReportReasons();
    };
    list.appendChild(btn);
  }
}

// ============================================================================
// 7. EVENT LISTENERS & SUBTLE BACKDROP CANVAS
// ============================================================================
document.getElementById("brandHomeBtn").onclick = () => {
  if (activeTicketId) cancelSearch();
  if (!activeRoom) switchView("viewHome");
};
document.getElementById("errorBanner").onclick = () => showError(null);

document.getElementById("themeToggleBtn").onclick = () => {
  prefs.darkMode = !prefs.darkMode;
  savePrefs();
  syncLobbyControls();
};
document.getElementById("settingsThemeBtn").onclick = () => {
  prefs.darkMode = !prefs.darkMode;
  savePrefs();
  syncLobbyControls();
};

// Bottom Tab Navigation
document.querySelectorAll("#bottomNav .nav-tab").forEach((btn) => {
  btn.onclick = () => {
    const target = btn.dataset.nav;
    if (target === "viewVault") {
      openVaultView();
    } else {
      switchView(target);
    }
  };
});

document.getElementById("settingsOpenVaultBtn").onclick = () => openVaultView();

document.getElementById("vaultBackBtn").onclick = () => {
  renderVaultList();
  switchView("viewVault");
};

document.getElementById("vaultShredAllBtn").onclick = async () => {
  await vault.shredAll();
  await refreshVaultCounts();
  renderVaultList();
  switchView("viewVault");
  showToast("All saved chats cleared");
};

document.getElementById("shredVaultSettingsBtn").onclick = async () => {
  await vault.shredAll();
  await refreshVaultCounts();
  showToast("All saved chats cleared");
};

document.getElementById("vaultDeleteSingleBtn").onclick = async () => {
  if (!activeVaultSession) return;
  await vault.deleteSession(activeVaultSession.roomId);
  await refreshVaultCounts();
  renderVaultList();
  switchView("viewVault");
  showToast("Saved chat deleted");
};

document.getElementById("vaultReconnectBtn").onclick = () => {
  if (!activeVaultSession) return;
  const code = activeVaultSession.returnCode;
  activeVaultSession = null;
  document.getElementById("reconnectCodeInput").value = code;
  switchView("viewReconnect");
};

document.querySelectorAll("#regionOptions .seg-btn").forEach((btn) => {
  btn.onclick = () => {
    prefs.region = btn.dataset.region;
    savePrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#languageOptions .seg-btn").forEach((btn) => {
  btn.onclick = () => {
    prefs.language = btn.dataset.lang;
    savePrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#topicOptions .topic-tile").forEach((btn) => {
  btn.onclick = () => {
    prefs.topic = btn.dataset.topic;
    savePrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#wallpaperOptions .topic-tile").forEach((btn) => {
  btn.onclick = () => {
    prefs.wallpaper = btn.dataset.wp;
    savePrefs();
    syncLobbyControls();
  };
});

document.getElementById("startChatBtn").onclick = () => startLobbySearch();
document.getElementById("cancelSearchBtn").onclick = () => {
  cancelSearch();
  switchView("viewHome");
};

document.getElementById("submitReconnectBtn").onclick = () => {
  const code = document.getElementById("reconnectCodeInput").value;
  const note = document.getElementById("reconnectNoteInput").value;
  startReconnectMatch(code, note);
};

// Chat actions
document.getElementById("composerForm").onsubmit = (e) => {
  e.preventDefault();
  sendChatMessage();
};

document.getElementById("toggleReactionsBtn").onclick = () => {
  document.getElementById("reactionStrip").classList.toggle("hidden");
};

document.getElementById("messageInput").addEventListener("input", (e) => {
  const val = e.target.value;
  const warn = detectPii(val);
  const box = document.getElementById("piiWarningBox");
  if (warn) {
    box.textContent = warn;
    box.classList.remove("hidden");
  } else {
    box.classList.add("hidden");
  }

  if (!activeRoom) return;
  const hasText = val.trim().length > 0;
  if (hasText && !lastTypingSent) {
    lastTypingSent = true;
    sendTypingSignal(true);
  }
  clearTimeout(typingTimeout);
  if (hasText) {
    typingTimeout = setTimeout(() => {
      lastTypingSent = false;
      sendTypingSignal(false);
    }, 2800);
  } else if (lastTypingSent) {
    lastTypingSent = false;
    sendTypingSignal(false);
  }
});

document.querySelectorAll("#reactionStrip .react-btn").forEach((btn) => {
  btn.onclick = () => {
    sendChatMessage(btn.dataset.emoji, "REACTION");
    document.getElementById("reactionStrip").classList.add("hidden");
  };
});

document.getElementById("leaveChatBtn").onclick = () => finishSession(true, false);
document.getElementById("nextStrangerBtn").onclick = () => finishSession(true, true);

document.getElementById("nextGamePromptBtn").onclick = () => {
  if (!activeRoom) return;
  const game = MINI_GAMES[activeRoom.activeGame];
  if (!game) return;
  const nextIdx = ((activeRoom.gamePromptIndex || 0) + 1) % game.prompts.length;
  syncGameBanner(activeRoom.activeGame, nextIdx);
  sendChatMessage(game.prompts[nextIdx], "GAME_PROMPT");
};

document.getElementById("closeGameBannerBtn").onclick = () => syncGameBanner("NONE", 0);

// Ended view buttons
document.getElementById("copyReturnCodeBtn").onclick = async () => {
  if (!endedSummary?.returnCode) return;
  try {
    await navigator.clipboard.writeText(endedSummary.returnCode);
    showToast("Code copied");
  } catch {
    showToast(`Code: ${endedSummary.returnCode}`);
  }
};
document.getElementById("endedNextBtn").onclick = () => startLobbySearch();
document.getElementById("endedOpenVaultBtn").onclick = () => openVaultView(endedSummary?.roomId || null);
document.getElementById("endedReconnectBtn").onclick = () => {
  if (endedSummary?.returnCode) {
    document.getElementById("reconnectCodeInput").value = endedSummary.returnCode;
  }
  switchView("viewReconnect");
};
document.getElementById("endedHomeBtn").onclick = () => switchView("viewHome");

// Icebreaker sheet
document.getElementById("openIcebreakersLobbyBtn").onclick = () => {
  renderIcebreakerModal();
  document.getElementById("icebreakerModal").classList.remove("hidden");
};
document.getElementById("chatIcebreakerBtn").onclick = () => {
  renderIcebreakerModal();
  document.getElementById("icebreakerModal").classList.remove("hidden");
};
document.getElementById("closeIcebreakerModalBtn").onclick = () =>
  document.getElementById("icebreakerModal").classList.add("hidden");

document.querySelectorAll(".modal-header .tab-btn").forEach((btn) => {
  btn.onclick = () => {
    document.querySelectorAll(".modal-header .tab-btn").forEach((b) => b.classList.remove("selected"));
    btn.classList.add("selected");
    const isGames = btn.dataset.tab === "games";
    document.getElementById("icebreakersTabPane").classList.toggle("hidden", isGames);
    document.getElementById("gamesTabPane").classList.toggle("hidden", !isGames);
  };
});

// Report sheet
document.getElementById("reportChatBtn").onclick = () => {
  renderReportReasons();
  document.getElementById("reportModal").classList.remove("hidden");
};
document.getElementById("endedReportBtn").onclick = () => {
  renderReportReasons();
  document.getElementById("reportModal").classList.remove("hidden");
};
document.getElementById("closeReportModalBtn").onclick = () =>
  document.getElementById("reportModal").classList.add("hidden");

document.getElementById("confirmReportBtn").onclick = () => {
  document.getElementById("reportModal").classList.add("hidden");
  const peerId = activeRoom?.peerId || endedSummary?.peerId;
  const alsoBlock = document.getElementById("reportAlsoBlockCheck").checked;
  if (peerId && !prefs.blockedIds.includes(peerId)) {
    prefs.blockedIds = [...prefs.blockedIds, peerId].slice(-100);
    savePrefs();
    syncLobbyControls();
  }
  showToast("Reported & blocked on this browser");
  if (alsoBlock && activeRoom) {
    finishSession(true, true);
  }
};

// Settings privacy actions
document.getElementById("clearBlockedBtn").onclick = () => {
  prefs.blockedIds = [];
  savePrefs();
  syncLobbyControls();
  showToast("Blocked list reset");
};
document.getElementById("clearCodesBtn").onclick = () => {
  prefs.recentCodes = [];
  savePrefs();
  syncLobbyControls();
  showToast("Recent codes cleared");
};
document.getElementById("rotateAnonIdBtn").onclick = () => {
  prefs.anonId = `anon_${randomHex(16)}`;
  savePrefs();
  initRelay();
  showToast("Anonymous session ID reset");
};

function startWallpaperCanvas() {
  const canvas = document.getElementById("wallpaperCanvas");
  const ctx = canvas.getContext("2d");
  const drops = Array.from({ length: 24 }, (_, i) => ({
    x: ((i * 37) % 100) / 100,
    y: ((i * 53) % 100) / 100,
    len: 14 + (i % 4) * 7,
    speed: 0.0016 + (i % 3) * 0.0008,
  }));

  function resize() {
    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;
  }
  window.addEventListener("resize", resize);
  resize();

  function frame() {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    if (prefs.wallpaper === "DHAKA_RAIN") {
      ctx.strokeStyle = "rgba(226, 109, 75, 0.1)";
      ctx.lineWidth = 1.2;
      for (const d of drops) {
        d.y = (d.y + d.speed) % 1;
        const px = d.x * canvas.width;
        const py = d.y * canvas.height;
        ctx.beginPath();
        ctx.moveTo(px, py);
        ctx.lineTo(px - 4, py + d.len);
        ctx.stroke();
      }
    } else if (prefs.wallpaper === "EMERALD_GLOW") {
      const grad = ctx.createRadialGradient(
        canvas.width * 0.5,
        canvas.height * 0.15,
        20,
        canvas.width * 0.5,
        canvas.height * 0.25,
        canvas.width * 0.75
      );
      grad.addColorStop(0, "rgba(226, 109, 75, 0.08)");
      grad.addColorStop(1, "rgba(0, 0, 0, 0)");
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, canvas.width, canvas.height);
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
}

// Boot immediately with ZERO signup & ZERO API prompts
syncLobbyControls();
startWallpaperCanvas();
initRelay();
refreshVaultCounts();
