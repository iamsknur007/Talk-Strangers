// Talk Stranges — Zero-Signup Cross-Platform Live Chat + Shared Rituals + Encrypted Web Vault (AES-256-GCM + IndexedDB)
// Wire-compatible 1:1 with the Android app (MQTT v3.1.1 over WSS + NIST AES-256-GCM room & commit-reveal encryption).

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
  if (!document.getElementById("bottomNav") && !window.location.search.includes("v=16")) {
    const sep = window.location.search ? "&" : "?";
    window.location.replace(`${window.location.pathname}${window.location.search}${sep}v=16${window.location.hash}`);
  }
})();

const TOPIC_PREFIX = "talkstranges/v2";
const LOBBY_TOPIC = `${TOPIC_PREFIX}/lobby`;
const GROUP_DIR_TOPIC = `${TOPIC_PREFIX}/groups/directory`;
const STORAGE_PREFS_KEY = "talk_stranges_prefs_v2";
const VAULT_DB_NAME = "talk_stranges_secure_vault_v1";
const BROKERS = [
  "wss://broker.emqx.io:8084/mqtt",
  "wss://broker.hivemq.com:8884/mqtt",
  "wss://test.mosquitto.org:8081/mqtt",
];

const MEMBER_COLOR_NAMES = ["Coral", "Sage", "Amber", "Teal", "Rose", "Indigo", "Olive", "Mauve"];
const MEMBER_ANIMALS = [
  "Owl",
  "Fox",
  "Finch",
  "Moth",
  "Heron",
  "Lynx",
  "Otter",
  "Sparrow",
  "Firefly",
  "Crane",
  "Badger",
  "Raven",
];

const DEFAULT_GROUP_TITLES = {
  ANY: "Midnight Strangers Circle",
  NIGHT_OWL: "Late Night Owls",
  CHAI_TALK: "Roadside Tong & Chai",
  ADVICE: "Honest Midnight Advice",
  GAMES: "Late Night Games Circle",
  MUSIC: "Shared Listening Lounge",
};

function fnv1aHash32(str) {
  let h = 0x811c9dc5;
  const s = String(str || "");
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return h >>> 0;
}

function colorIndexForAnonId(anonId) {
  return fnv1aHash32(anonId) % 8;
}

function autoAliasForAnonId(anonId) {
  const h = fnv1aHash32(anonId);
  const cIdx = h % 8;
  const aIdx = Math.floor(h / 8) % MEMBER_ANIMALS.length;
  return `${MEMBER_COLOR_NAMES[cIdx]} ${MEMBER_ANIMALS[aIdx]}`;
}

function sanitizeNickname(raw) {
  return String(raw || "")
    .replace(/[\u0000-\u001F\u007F@]/g, "")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 22);
}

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

const AMBIENT_SOUNDS = {
  RAIN: {
    title: "Monsoon Rain",
    subtitle: "Steady late-night rain on tin & leaves",
    shortLabel: "Rain",
  },
  TRAIN: {
    title: "Midnight Train",
    subtitle: "Sleeping-car hum & gentle track rhythm",
    shortLabel: "Train",
  },
  VINYL: {
    title: "Vinyl Warmth",
    subtitle: "Soft room tone & warm dust crackle",
    shortLabel: "Vinyl",
  },
  NONE: {
    title: "Silence",
    subtitle: "Turn off shared room audio",
    shortLabel: "Off",
  },
};

const BLIND_CARD_PROMPTS = [
  "What's something you pretend not to care about, but actually do?",
  "Honest first impression of our vibe in three words?",
  "এমন একটা কথা যা আজ কাউকে বলতে ইচ্ছে করছে কিন্তু বলা হয়নি?",
  "What song or memory matches your exact mood tonight?",
  "What's a quiet dream you haven't told your friends yet?",
  "রাত ২টায় একা হাঁটতে বের হলে কোথায় যেতে চাইবে?",
  "What truth did it take you too long to accept?",
  "If tonight had a movie title, what would you call it?",
];

const CURATED_YOUTUBE_MIXES = [
  {
    trackId: "yt_lofi_girl",
    sourceType: "YOUTUBE",
    title: "lofi hip hop radio — beats to relax/study to",
    artist: "Lofi Girl · Live Stream",
    mediaRef: "jfKfPfyJRdk",
    thumbnailUrl: "https://i.ytimg.com/vi/jfKfPfyJRdk/hqdefault.jpg",
  },
  {
    trackId: "yt_synthwave",
    sourceType: "YOUTUBE",
    title: "synthwave radio — chill & retro night drive",
    artist: "Lofi Girl · Synthwave",
    mediaRef: "4xDzrJKXOOY",
    thumbnailUrl: "https://i.ytimg.com/vi/4xDzrJKXOOY/hqdefault.jpg",
  },
  {
    trackId: "yt_chillhop",
    sourceType: "YOUTUBE",
    title: "Chillhop Radio — jazzy & lofi hip hop beats",
    artist: "Chillhop Music",
    mediaRef: "5yx6BWlEVcY",
    thumbnailUrl: "https://i.ytimg.com/vi/5yx6BWlEVcY/hqdefault.jpg",
  },
  {
    trackId: "yt_coffee_jazz",
    sourceType: "YOUTUBE",
    title: "Relaxing Jazz Piano Radio — Slow Midnight Café",
    artist: "Cafe Music BGM",
    mediaRef: "Dx5qFachd3A",
    thumbnailUrl: "https://i.ytimg.com/vi/Dx5qFachd3A/hqdefault.jpg",
  },
  {
    trackId: "yt_dark_ambient",
    sourceType: "YOUTUBE",
    title: "dark ambient radio — quiet late-night focus",
    artist: "Lofi Girl · Ambient",
    mediaRef: "S_MOd40zlYU",
    thumbnailUrl: "https://i.ytimg.com/vi/S_MOd40zlYU/hqdefault.jpg",
  },
];

const CURATED_RADIO_STATIONS = [
  {
    trackId: "rad_groovesalad",
    sourceType: "RADIO",
    title: "Groove Salad — Ambient & Downtempo Beats",
    artist: "SomaFM · 24/7 Ad-Free",
    mediaRef: "https://ice2.somafm.com/groovesalad-128-mp3",
    thumbnailUrl: "",
  },
  {
    trackId: "rad_lush",
    sourceType: "RADIO",
    title: "Lush — Mellow Female Vocals & Dream Indie",
    artist: "SomaFM · 24/7 Ad-Free",
    mediaRef: "https://ice2.somafm.com/lush-128-mp3",
    thumbnailUrl: "",
  },
  {
    trackId: "rad_nightride",
    sourceType: "RADIO",
    title: "Nightride FM — Midnight Synthwave",
    artist: "Nightride · 24/7 Stream",
    mediaRef: "https://stream.nightride.fm/nightride.m4a",
    thumbnailUrl: "",
  },
  {
    trackId: "rad_chillsynth",
    sourceType: "RADIO",
    title: "Chillsynth FM — Warm Lo-Fi & Chillwave",
    artist: "Nightride · 24/7 Stream",
    mediaRef: "https://stream.nightride.fm/chillsynth.m4a",
    thumbnailUrl: "",
  },
  {
    trackId: "rad_secretagent",
    sourceType: "RADIO",
    title: "Secret Agent — Vintage Lounge & Soundtrack",
    artist: "SomaFM · 24/7 Ad-Free",
    mediaRef: "https://ice2.somafm.com/secretagent-128-mp3",
    thumbnailUrl: "",
  },
  {
    trackId: "rad_dronezone",
    sourceType: "RADIO",
    title: "Drone Zone — Atmospheric Space & Calm",
    artist: "SomaFM · 24/7 Ad-Free",
    mediaRef: "https://ice2.somafm.com/dronezone-128-mp3",
    thumbnailUrl: "",
  },
];

const RADIO_QUICK_TAGS = ["Bangla", "Lofi", "Indie", "Jazz", "Acoustic", "Classical"];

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
// 1. CRYPTOGRAPHIC HELPERS (Web Crypto AES-256-GCM — Vault, Transport & Rituals)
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

function humanPreviewFor(kind, text) {
  if (kind === "BLIND_CARD") {
    try {
      const p = JSON.parse(text);
      return p?.prompt ? `Blind Card · ${p.prompt}` : "Revealed Blind Answer Card";
    } catch {
      return "Revealed Blind Answer Card";
    }
  }
  if (kind === "TRUST_CAPSULE") {
    try {
      const p = JSON.parse(text);
      return p?.label ? `Trust Capsule · ${p.label}` : "Unlocked Trust Capsule";
    } catch {
      return "Unlocked Trust Capsule";
    }
  }
  if (kind === "NAPKIN_SKETCH") {
    return "Shared Napkin Sketch";
  }
  if (kind === "SHARED_TRACK") {
    try {
      const p = JSON.parse(text);
      return p?.title ? `Shared Track · ${p.title}` : "Shared Music Track";
    } catch {
      return "Shared Music Track";
    }
  }
  return String(text || "");
}

function extractYouTubeVideoId(input) {
  const raw = String(input || "").trim();
  if (!raw) return null;
  if (/^[A-Za-z0-9_-]{11}$/.test(raw)) return raw;
  const watchMatch = raw.match(/[?&]v=([A-Za-z0-9_-]{11})/);
  if (watchMatch?.[1]) return watchMatch[1];
  const pathMatch = raw.match(
    /(?:youtu\.be\/|youtube(?:-nocookie)?\.com\/(?:embed|shorts|live|v)\/)([A-Za-z0-9_-]{11})/i
  );
  return pathMatch?.[1] || null;
}

function resolveTrackThumbUrl(track) {
  if (!track) return "";
  if (track.thumbnailUrl && /^https:\/\//i.test(track.thumbnailUrl)) {
    return track.thumbnailUrl;
  }
  if (track.sourceType === "YOUTUBE" && /^[A-Za-z0-9_-]{11}$/.test(track.mediaRef || "")) {
    return `https://i.ytimg.com/vi/${track.mediaRef}/hqdefault.jpg`;
  }
  return "";
}

function resolveTrackExternalUrl(track) {
  if (!track) return "https://www.youtube.com";
  if (track.sourceType === "YOUTUBE") {
    const vid = extractYouTubeVideoId(track.mediaRef) || "";
    return vid ? `https://www.youtube.com/watch?v=${vid}` : "https://www.youtube.com";
  }
  return /^https:\/\//i.test(track.mediaRef || "") ? track.mediaRef : "https://www.youtube.com";
}

function sourceShortLabel(sourceType) {
  if (sourceType === "YOUTUBE") return "YouTube";
  if (sourceType === "RADIO") return "Live Radio";
  return "Full Track";
}

function formatTrackSecLabel(totalSec) {
  const safe = Math.max(0, Math.floor(Number(totalSec) || 0));
  const hrs = Math.floor(safe / 3600);
  const mins = Math.floor((safe % 3600) / 60);
  const secs = safe % 60;
  if (hrs > 0) {
    return `${hrs}:${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
  }
  return `${mins}:${String(secs).padStart(2, "0")}`;
}

// ============================================================================
// 2. PROCEDURAL WEB AUDIO SOUNDSCAPE ENGINE (Zero MP3 Assets, Zero Permissions)
// ============================================================================
class WebAmbientAudioEngine {
  constructor() {
    this.ctx = null;
    this.masterGain = null;
    this.activeSourceNodes = [];
    this.cadenceTimer = null;
    this.pinkBuffer = null;
    this.brownBuffer = null;
    this.crackleBuffer = null;
    this.currentSound = "NONE";
    this.isMuted = false;
    this.isDucked = false;
  }

  ensureContext() {
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return null;
      this.ctx = new AudioCtx();
      this.masterGain = this.ctx.createGain();
      this.masterGain.gain.value = 0.0001;
      this.masterGain.connect(this.ctx.destination);
      this.buildBuffers();
    }
    return this.ctx;
  }

  unlock() {
    const ctx = this.ensureContext();
    if (ctx && ctx.state === "suspended") {
      ctx.resume().catch(() => {});
    }
  }

  buildBuffers() {
    if (!this.ctx) return;
    const sr = this.ctx.sampleRate;
    const len = sr * 5; // 5-second seamless buffers

    this.pinkBuffer = this.ctx.createBuffer(1, len, sr);
    this.brownBuffer = this.ctx.createBuffer(1, len, sr);
    this.crackleBuffer = this.ctx.createBuffer(1, len, sr);

    const pinkOut = this.pinkBuffer.getChannelData(0);
    const brownOut = this.brownBuffer.getChannelData(0);
    const crackleOut = this.crackleBuffer.getChannelData(0);

    let b0 = 0;
    let b1 = 0;
    let b2 = 0;
    let brown = 0;
    let dropEnv = 0;

    for (let i = 0; i < len; i++) {
      const white = Math.random() * 2 - 1;
      b0 = 0.99765 * b0 + white * 0.099046;
      b1 = 0.963 * b1 + white * 0.2965164;
      b2 = 0.57 * b2 + white * 1.0526913;
      const pink = (b0 + b1 + b2 + white * 0.1848) * 0.16;
      brown = (brown + 0.024 * white) / 1.024;

      if (Math.random() < 0.0014) {
        dropEnv = 0.25 + Math.random() * 0.45;
      }
      dropEnv *= 0.95;

      // Cross-fade edges slightly for seamless loop
      const edgeFade = i < 600 ? i / 600 : i > len - 600 ? (len - i) / 600 : 1;
      pinkOut[i] = pink * edgeFade;
      brownOut[i] = brown * 0.65 * edgeFade;
      crackleOut[i] = dropEnv * white * 0.5 * edgeFade;
    }
  }

  teardownSources() {
    clearInterval(this.cadenceTimer);
    this.cadenceTimer = null;
    for (const node of this.activeSourceNodes) {
      try {
        node.stop?.();
        node.disconnect?.();
      } catch {}
    }
    this.activeSourceNodes = [];
  }

  update(sound, muted, ducked = this.isDucked) {
    const prevSound = this.currentSound;
    this.currentSound = sound || "NONE";
    this.isMuted = Boolean(muted);
    this.isDucked = Boolean(ducked);

    if (this.currentSound === "NONE" || this.isMuted) {
      if (this.ctx && this.masterGain) {
        this.masterGain.gain.setTargetAtTime(0.0001, this.ctx.currentTime, 0.14);
      }
      if (this.currentSound === "NONE") {
        setTimeout(() => {
          if (this.currentSound === "NONE") this.teardownSources();
        }, 350);
      }
      return true;
    }

    const ctx = this.ensureContext();
    if (!ctx) return false;
    if (ctx.state === "suspended") {
      ctx.resume().catch(() => {});
    }

    if (prevSound !== this.currentSound || this.activeSourceNodes.length === 0) {
      this.teardownSources();
      this.mountPresetGraph(this.currentSound);
    }

    const targetGain = this.isDucked ? 0.1 : 0.32;
    this.masterGain.gain.setTargetAtTime(targetGain, ctx.currentTime, 0.22);
    return ctx.state === "running";
  }

  mountPresetGraph(sound) {
    const ctx = this.ctx;
    if (!ctx || !this.masterGain) return;

    if (sound === "RAIN") {
      const pinkSrc = ctx.createBufferSource();
      pinkSrc.buffer = this.pinkBuffer;
      pinkSrc.loop = true;

      const lp = ctx.createBiquadFilter();
      lp.type = "lowpass";
      lp.frequency.value = 1650;

      const lfo = ctx.createOscillator();
      const lfoGain = ctx.createGain();
      lfo.frequency.value = 0.11;
      lfoGain.gain.value = 260;
      lfo.connect(lfoGain);
      lfoGain.connect(lp.frequency);

      const dropSrc = ctx.createBufferSource();
      dropSrc.buffer = this.crackleBuffer;
      dropSrc.loop = true;
      const bp = ctx.createBiquadFilter();
      bp.type = "bandpass";
      bp.frequency.value = 2200;
      bp.Q.value = 0.8;
      const dropGain = ctx.createGain();
      dropGain.gain.value = 0.35;

      pinkSrc.connect(lp);
      lp.connect(this.masterGain);

      dropSrc.connect(bp);
      bp.connect(dropGain);
      dropGain.connect(this.masterGain);

      pinkSrc.start();
      dropSrc.start();
      lfo.start();
      this.activeSourceNodes.push(pinkSrc, dropSrc, lfo, lp, bp, dropGain, lfoGain);
    } else if (sound === "TRAIN") {
      const brownSrc = ctx.createBufferSource();
      brownSrc.buffer = this.brownBuffer;
      brownSrc.loop = true;

      const lp = ctx.createBiquadFilter();
      lp.type = "lowpass";
      lp.frequency.value = 310;

      brownSrc.connect(lp);
      lp.connect(this.masterGain);
      brownSrc.start();

      // Rhythmic rail joint "da-dum ... da-dum" pulse
      const clackSrc = ctx.createBufferSource();
      clackSrc.buffer = this.pinkBuffer;
      clackSrc.loop = true;
      const clackFilter = ctx.createBiquadFilter();
      clackFilter.type = "bandpass";
      clackFilter.frequency.value = 420;
      clackFilter.Q.value = 1.4;
      const clackGain = ctx.createGain();
      clackGain.gain.value = 0.0001;

      clackSrc.connect(clackFilter);
      clackFilter.connect(clackGain);
      clackGain.connect(this.masterGain);
      clackSrc.start();

      const triggerBeat = () => {
        if (!this.ctx || this.currentSound !== "TRAIN" || this.isMuted) return;
        const t = this.ctx.currentTime;
        clackGain.gain.cancelScheduledValues(t);
        clackGain.gain.setValueAtTime(0.001, t);
        clackGain.gain.linearRampToValueAtTime(0.32, t + 0.02);
        clackGain.gain.exponentialRampToValueAtTime(0.01, t + 0.14);
        clackGain.gain.linearRampToValueAtTime(0.24, t + 0.24);
        clackGain.gain.exponentialRampToValueAtTime(0.001, t + 0.39);
      };
      triggerBeat();
      this.cadenceTimer = setInterval(triggerBeat, 1420);

      this.activeSourceNodes.push(brownSrc, clackSrc, lp, clackFilter, clackGain);
    } else if (sound === "VINYL") {
      const brownSrc = ctx.createBufferSource();
      brownSrc.buffer = this.brownBuffer;
      brownSrc.loop = true;
      const brownGain = ctx.createGain();
      brownGain.gain.value = 0.28;

      const crackleSrc = ctx.createBufferSource();
      crackleSrc.buffer = this.crackleBuffer;
      crackleSrc.loop = true;
      const hp = ctx.createBiquadFilter();
      hp.type = "highpass";
      hp.frequency.value = 1400;
      const crackleGain = ctx.createGain();
      crackleGain.gain.value = 0.42;

      const warmOsc = ctx.createOscillator();
      warmOsc.type = "sine";
      warmOsc.frequency.value = 110;
      const warmGain = ctx.createGain();
      warmGain.gain.value = 0.018;

      brownSrc.connect(brownGain);
      brownGain.connect(this.masterGain);

      crackleSrc.connect(hp);
      hp.connect(crackleGain);
      crackleGain.connect(this.masterGain);

      warmOsc.connect(warmGain);
      warmGain.connect(this.masterGain);

      brownSrc.start();
      crackleSrc.start();
      warmOsc.start();
      this.activeSourceNodes.push(brownSrc, crackleSrc, warmOsc, brownGain, hp, crackleGain, warmGain);
    }
  }
}

// ============================================================================
// 2B. SHARED LISTENING MEDIA CONTROLLER & ZERO-KEY DISCOVERY (YOUTUBE + RADIO + PREVIEWS)
// ============================================================================
class WebMusicController {
  constructor({ onUserYtStateChange, onYtEmbedError, onYtMetaResolved, onPreviewEnded }) {
    this.onUserYtStateChange = onUserYtStateChange;
    this.onYtEmbedError = onYtEmbedError;
    this.onYtMetaResolved = onYtMetaResolved;
    this.onPreviewEnded = onPreviewEnded;

    this.ytApiPromise = null;
    this.ytPlayer = null;
    this.ytReady = false;
    this.loadedYtId = null;
    this.pendingYtCommand = null;
    this.ytSuppressUntil = 0;

    this.audio = new Audio();
    this.audio.preload = "none";
    this.loadedAudioUrl = "";
    this.activeSourceType = null;
    this.isDucked = false;

    this.audio.addEventListener("ended", () => {
      if (this.activeSourceType === "PREVIEW") {
        this.onPreviewEnded?.();
      }
    });
  }

  setDucked(ducked) {
    const next = Boolean(ducked);
    if (this.isDucked === next) return;
    this.isDucked = next;
    try {
      this.audio.volume = next ? 0.22 : 1.0;
    } catch {}
    if (this.ytPlayer && this.ytReady) {
      try {
        this.ytPlayer.setVolume?.(next ? 22 : 100);
      } catch {}
    }
  }

  ensureYouTubeApi() {
    if (window.YT && window.YT.Player) return Promise.resolve(window.YT);
    if (this.ytApiPromise) return this.ytApiPromise;

    this.ytApiPromise = new Promise((resolve) => {
      const prevCb = window.onYouTubeIframeAPIReady;
      window.onYouTubeIframeAPIReady = () => {
        if (typeof prevCb === "function") prevCb();
        resolve(window.YT);
      };
      if (!document.getElementById("ytIframeApiScript")) {
        const script = document.createElement("script");
        script.id = "ytIframeApiScript";
        script.src = "https://www.youtube.com/iframe_api";
        script.async = true;
        document.head.appendChild(script);
      }
    });
    return this.ytApiPromise;
  }

  async ensureYtPlayer() {
    const YT = await this.ensureYouTubeApi();
    if (this.ytPlayer && this.ytReady) return this.ytPlayer;
    if (this.ytPlayer) return null;

    return new Promise((resolve) => {
      this.ytPlayer = new YT.Player("ytPlayerHost", {
        width: "100%",
        height: "100%",
        playerVars: {
          autoplay: 0,
          playsinline: 1,
          controls: 1,
          rel: 0,
          modestbranding: 1,
          origin: window.location.origin,
        },
        events: {
          onReady: () => {
            this.ytReady = true;
            if (this.pendingYtCommand) {
              const cmd = this.pendingYtCommand;
              this.pendingYtCommand = null;
              this.applyYouTubeState(cmd);
            }
            resolve(this.ytPlayer);
          },
          onStateChange: (ev) => {
            const state = ev?.data;
            if (state === 1 || state === 2 || state === 5) {
              try {
                const vd = this.ytPlayer?.getVideoData?.();
                if (vd?.title) {
                  this.onYtMetaResolved?.(this.loadedYtId, vd.title, vd.author || "");
                }
              } catch {}
            }
            if (performance.now() < this.ytSuppressUntil) return;
            if (state === 1) {
              const pos = Number(this.ytPlayer?.getCurrentTime?.() || 0);
              this.onUserYtStateChange?.(true, pos);
            } else if (state === 2) {
              const pos = Number(this.ytPlayer?.getCurrentTime?.() || 0);
              this.onUserYtStateChange?.(false, pos);
            }
          },
          onError: (ev) => {
            const code = Number(ev?.data || 150);
            this.onYtEmbedError?.(code);
          },
        },
      });
    });
  }

  stopHtmlAudio() {
    try {
      this.audio.pause();
      if (this.loadedAudioUrl) {
        this.audio.removeAttribute("src");
        this.audio.load();
      }
    } catch {}
    this.loadedAudioUrl = "";
  }

  stopYouTube() {
    this.pendingYtCommand = null;
    this.loadedYtId = null;
    if (this.ytPlayer && this.ytReady) {
      this.ytSuppressUntil = performance.now() + 900;
      try {
        this.ytPlayer.stopVideo();
      } catch {}
    }
  }

  stopAll() {
    this.activeSourceType = null;
    this.stopHtmlAudio();
    this.stopYouTube();
  }

  getCurrentPositionSec() {
    if (this.activeSourceType === "YOUTUBE" && this.ytPlayer && this.ytReady) {
      try {
        return Math.max(0, Number(this.ytPlayer.getCurrentTime() || 0));
      } catch {
        return 0;
      }
    }
    if (this.activeSourceType === "PREVIEW") {
      return Math.max(0, Number(this.audio.currentTime || 0));
    }
    return 0;
  }

  sync({ track, isPlaying, targetPositionSec, muted }) {
    if (!track) {
      this.stopAll();
      return;
    }

    if (track.sourceType === "YOUTUBE") {
      this.activeSourceType = "YOUTUBE";
      this.stopHtmlAudio();
      const videoId = extractYouTubeVideoId(track.mediaRef);
      if (!videoId) return;
      const cmd = {
        videoId,
        isPlaying: Boolean(isPlaying),
        positionSec: Math.max(0, Number(targetPositionSec || 0)),
        muted: Boolean(muted),
      };
      if (!this.ytReady) {
        this.pendingYtCommand = cmd;
        this.ensureYtPlayer();
      } else {
        this.applyYouTubeState(cmd);
      }
      return;
    }

    // HTTPS Live Radio or 30-second Song Preview
    this.activeSourceType = track.sourceType;
    this.stopYouTube();
    const url = String(track.mediaRef || "").trim();
    if (!/^https:\/\//i.test(url)) return;

    this.audio.muted = Boolean(muted);
    this.audio.volume = this.isDucked ? 0.22 : 1.0;
    if (this.loadedAudioUrl !== url) {
      this.loadedAudioUrl = url;
      this.audio.src = url;
      if (track.sourceType === "PREVIEW" && targetPositionSec > 0.5) {
        const startAt = Number(targetPositionSec);
        this.audio.addEventListener(
          "loadedmetadata",
          () => {
            try {
              const dur =
                Number.isFinite(this.audio.duration) && this.audio.duration > 0
                  ? this.audio.duration
                  : Infinity;
              if (startAt < dur) {
                this.audio.currentTime = startAt;
              }
            } catch {}
          },
          { once: true }
        );
      }
    } else if (track.sourceType === "PREVIEW") {
      const cur = Number(this.audio.currentTime || 0);
      if (Math.abs(cur - targetPositionSec) > 2.5) {
        try {
          this.audio.currentTime = Math.max(0, targetPositionSec);
        } catch {}
      }
    }

    if (isPlaying) {
      this.audio.play().catch(() => {});
    } else {
      this.audio.pause();
    }
  }

  applyYouTubeState({ videoId, isPlaying, positionSec, muted }) {
    if (!this.ytPlayer || !this.ytReady) return;
    this.ytSuppressUntil = performance.now() + 950;
    try {
      if (muted) this.ytPlayer.mute();
      else this.ytPlayer.unMute();
      this.ytPlayer.setVolume?.(this.isDucked ? 22 : 100);

      if (this.loadedYtId !== videoId) {
        this.loadedYtId = videoId;
        if (isPlaying) {
          this.ytPlayer.loadVideoById({ videoId, startSeconds: positionSec });
        } else {
          this.ytPlayer.cueVideoById({ videoId, startSeconds: positionSec });
        }
        return;
      }

      const currentSec = Number(this.ytPlayer.getCurrentTime?.() || 0);
      const durationSec = Number(this.ytPlayer.getDuration?.() || 0);
      // Only seek non-live VODs when drift > 2.8 seconds
      if (durationSec > 0 && Math.abs(currentSec - positionSec) > 2.8) {
        this.ytPlayer.seekTo(positionSec, true);
      }

      const playerState = this.ytPlayer.getPlayerState?.();
      if (isPlaying && playerState !== 1 && playerState !== 3) {
        this.ytPlayer.playVideo();
      } else if (!isPlaying && playerState === 1) {
        this.ytPlayer.pauseVideo();
      }
    } catch {}
  }
}

async function fetchJsonWithTimeout(url, timeoutMs = 5500) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function resolveYouTubeTrackWeb(rawInput) {
  const videoId = extractYouTubeVideoId(rawInput);
  if (!videoId) return null;
  const thumb = `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;
  try {
    const watchUrl = `https://www.youtube.com/watch?v=${videoId}`;
    const data = await fetchJsonWithTimeout(
      `https://noembed.com/embed?url=${encodeURIComponent(watchUrl)}`,
      4500
    );
    return {
      trackId: `trk_${Date.now()}_${randomHex(6)}`,
      sourceType: "YOUTUBE",
      title: String(data?.title || "YouTube Music Session").slice(0, 150),
      artist: String(data?.author_name || "YouTube").slice(0, 110),
      mediaRef: videoId,
      thumbnailUrl: String(data?.thumbnail_url || thumb),
    };
  } catch {
    return {
      trackId: `trk_${Date.now()}_${randomHex(6)}`,
      sourceType: "YOUTUBE",
      title: "YouTube Music Session",
      artist: "YouTube",
      mediaRef: videoId,
      thumbnailUrl: thumb,
    };
  }
}

async function searchRadioStationsWeb(rawQuery) {
  const q = String(rawQuery || "").trim();
  if (!q) return CURATED_RADIO_STATIONS;

  const isBangla = q.toLowerCase() === "bangla" || q.toLowerCase() === "bangladesh";
  const mirrors = ["https://de1.api.radio-browser.info", "https://at1.api.radio-browser.info"];

  for (const host of mirrors) {
    try {
      const paths = isBangla
        ? [
            `${host}/json/stations/search?countrycode=BD&hidebroken=true&order=clickcount&reverse=true&limit=20`,
            `${host}/json/stations/search?name=bangla&hidebroken=true&order=clickcount&reverse=true&limit=16`,
          ]
        : [
            `${host}/json/stations/search?name=${encodeURIComponent(q)}&hidebroken=true&order=clickcount&reverse=true&limit=24`,
          ];

      const batches = await Promise.all(paths.map((u) => fetchJsonWithTimeout(u, 6000).catch(() => [])));
      const seenUrls = new Set();
      const out = [];
      for (const arr of batches) {
        if (!Array.isArray(arr)) continue;
        for (const st of arr) {
          const streamUrl = String(st?.url_resolved || st?.url || "").trim();
          if (!/^https:\/\//i.test(streamUrl) || seenUrls.has(streamUrl)) continue;
          const codec = String(st?.codec || "").toUpperCase();
          if (codec && !["MP3", "AAC", "AAC+", "OGG"].some((c) => codec.includes(c))) continue;
          const name = String(st?.name || "").trim();
          if (!name) continue;
          seenUrls.add(streamUrl);

          const country = String(st?.countrycode || "").trim();
          const tags = String(st?.tags || "")
            .split(",")
            .map((t) => t.trim())
            .filter(Boolean)
            .slice(0, 2)
            .join(" · ");
          const subParts = [country, tags || codec || "Live Radio"].filter(Boolean);
          const favicon = String(st?.favicon || "").trim();

          out.push({
            trackId: `trk_${Date.now()}_${randomHex(5)}`,
            sourceType: "RADIO",
            title: name.slice(0, 140),
            artist: subParts.join(" · ").slice(0, 110) || "24/7 Live Radio",
            mediaRef: streamUrl,
            thumbnailUrl: /^https:\/\//i.test(favicon) ? favicon : "",
          });
          if (out.length >= 22) break;
        }
      }
      return out;
    } catch {
      // failover to next Radio Browser mirror
    }
  }
  throw new Error("Radio directory temporarily unreachable");
}

const PIPED_CORS_MIRRORS = [
  "https://pipedapi.kavin.rocks",
  "https://pipedapi.adminforge.de",
  "https://api.piped.private.coffee",
  "https://pipedapi.leptons.xyz",
  "https://pipedapi.ducks.party",
  "https://pipedapi.drgns.space",
];

const INVIDIOUS_CORS_MIRRORS = [
  "https://inv.nadeko.net",
  "https://yewtu.be",
  "https://invidious.nerdvpn.de",
];

function parsePipedSearchPayload(payload) {
  const items = Array.isArray(payload?.items) ? payload.items : [];
  const results = [];
  const seen = new Set();
  for (const item of items) {
    const type = String(item?.type || "stream");
    if (type && type !== "stream") continue;
    if (item?.isShort === true) continue;
    const rawUrl = String(item?.url || "");
    const videoId =
      extractYouTubeVideoId(`https://www.youtube.com${rawUrl}`) || extractYouTubeVideoId(rawUrl);
    if (!videoId || seen.has(videoId)) continue;
    const dur = Number(item?.duration || 0);
    if (dur > 0 && dur <= 45) continue;
    const title = String(item?.title || "").trim();
    if (!title) continue;
    seen.add(videoId);
    const uploader = String(item?.uploaderName || "YouTube").trim() || "YouTube";
    const durText = dur > 0 ? formatTrackSecLabel(dur) : "LIVE";
    const rawThumb = String(item?.thumbnail || "").trim();
    const thumb = /^https:\/\//i.test(rawThumb)
      ? rawThumb
      : `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;
    results.push({
      trackId: `trk_${Date.now()}_${randomHex(5)}`,
      sourceType: "YOUTUBE",
      title: title.slice(0, 150),
      artist: `${uploader} · ${durText}`.slice(0, 110),
      mediaRef: videoId,
      thumbnailUrl: thumb,
    });
    if (results.length >= 16) break;
  }
  return results;
}

function parseInvidiousSearchPayload(payload) {
  const items = Array.isArray(payload) ? payload : [];
  const results = [];
  const seen = new Set();
  for (const item of items) {
    const videoId = extractYouTubeVideoId(item?.videoId);
    if (!videoId || seen.has(videoId)) continue;
    const dur = Number(item?.lengthSeconds || 0);
    if (dur > 0 && dur <= 45) continue;
    const title = String(item?.title || "").trim();
    if (!title) continue;
    seen.add(videoId);
    const author = String(item?.author || "YouTube").trim() || "YouTube";
    const durText = dur > 0 ? formatTrackSecLabel(dur) : "LIVE";
    results.push({
      trackId: `trk_${Date.now()}_${randomHex(5)}`,
      sourceType: "YOUTUBE",
      title: title.slice(0, 150),
      artist: `${author} · ${durText}`.slice(0, 110),
      mediaRef: videoId,
      thumbnailUrl: `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
    });
    if (results.length >= 16) break;
  }
  return results;
}

async function searchYouTubeSongsWeb(rawQuery) {
  const q = String(rawQuery || "").trim();
  if (!q) return [];
  if (extractYouTubeVideoId(q)) {
    const single = await resolveYouTubeTrackWeb(q);
    return single ? [single] : [];
  }

  const encoded = encodeURIComponent(q);

  // Wave 1: Race top 3 CORS-enabled Piped mirrors in parallel for fast response, then sequential failover
  const firstWave = PIPED_CORS_MIRRORS.slice(0, 3).map(async (host) => {
    const data = await fetchJsonWithTimeout(`${host}/search?q=${encoded}&filter=videos`, 4500);
    const parsed = parsePipedSearchPayload(data);
    if (parsed.length === 0) throw new Error("Empty Piped result");
    return parsed;
  });
  try {
    return await Promise.any(firstWave);
  } catch {
    // continue to remaining Piped mirrors
  }

  for (const host of PIPED_CORS_MIRRORS.slice(3)) {
    try {
      const data = await fetchJsonWithTimeout(`${host}/search?q=${encoded}&filter=videos`, 4500);
      const parsed = parsePipedSearchPayload(data);
      if (parsed.length > 0) return parsed;
    } catch {
      // try next mirror
    }
  }

  // Wave 2: Invidious CORS mirrors + live instance directory failover
  const invHosts = [...INVIDIOUS_CORS_MIRRORS];
  try {
    const directory = await fetchJsonWithTimeout(
      "https://api.invidious.io/instances.json?sort_by=health",
      3800
    );
    if (Array.isArray(directory)) {
      for (const entry of directory) {
        const meta = entry?.[1];
        if (
          meta?.type === "https" &&
          meta?.api === true &&
          meta?.cors === true &&
          typeof meta?.uri === "string" &&
          /^https:\/\//i.test(meta.uri)
        ) {
          const cleanUri = meta.uri.replace(/\/+$/, "");
          if (!invHosts.includes(cleanUri)) invHosts.push(cleanUri);
          if (invHosts.length >= 7) break;
        }
      }
    }
  } catch {
    // ignore directory lookup failure
  }

  for (const host of invHosts) {
    try {
      const data = await fetchJsonWithTimeout(
        `${host}/api/v1/search?q=${encoded}&type=video`,
        4500
      );
      const parsed = parseInvidiousSearchPayload(data);
      if (parsed.length > 0) return parsed;
    } catch {
      // try next mirror
    }
  }

  throw new Error(
    "YouTube search mirrors are busy — paste any YouTube link directly or try Full Songs!"
  );
}

async function findPlayableYouTubeAlternativeWeb(blockedTrack) {
  if (!blockedTrack || blockedTrack.sourceType !== "YOUTUBE") return null;
  const cleanTitle = String(blockedTrack.title || "")
    .replace(/\s*\(Official.*?\)|\s*\[Official.*?\]/gi, "")
    .trim();
  if (!cleanTitle || cleanTitle === "YouTube Music Session") return null;

  const cleanArtist = String(blockedTrack.artist || "")
    .replace(/\s*-\s*Topic$/i, "")
    .split("·")[0]
    .trim();
  const useArtist = cleanArtist && cleanArtist.toLowerCase() !== "youtube" ? cleanArtist : "";
  const queries = useArtist
    ? [`${cleanTitle} ${useArtist} lyrics`, `${cleanTitle} ${useArtist} full song`]
    : [`${cleanTitle} lyrics`, `${cleanTitle} full song`];

  for (const q of queries) {
    try {
      const candidates = await searchYouTubeSongsWeb(q);
      const match = candidates.find(
        (c) => c.mediaRef !== blockedTrack.mediaRef && !/-\s*Topic/i.test(c.artist || "")
      );
      if (match) return match;
    } catch {
      // try next query
    }
  }
  return null;
}

async function fetchAudiusFullTracksWeb(encodedQuery) {
  const hosts = ["https://api.audius.co"];
  try {
    const dir = await fetchJsonWithTimeout("https://api.audius.co", 3500);
    if (Array.isArray(dir?.data)) {
      for (const h of dir.data) {
        const clean = String(h || "").trim().replace(/\/+$/, "");
        if (/^https:\/\//i.test(clean) && !hosts.includes(clean)) {
          hosts.push(clean);
          if (hosts.length >= 3) break;
        }
      }
    }
  } catch {
    // keep primary api.audius.co gateway
  }

  for (const host of hosts) {
    try {
      const payload = await fetchJsonWithTimeout(
        `${host}/v1/tracks/search?query=${encodedQuery}&limit=16&app_name=TalkStranges`,
        5500
      );
      const items = Array.isArray(payload?.data) ? payload.data : [];
      const tracks = [];
      for (const item of items) {
        if (item?.is_streamable === false) continue;
        const id = String(item?.id || "").trim();
        const title = String(item?.title || "").trim();
        const dur = Number(item?.duration || 0);
        if (!id || !title || dur < 45) continue;
        const artist = String(item?.user?.name || "Independent Artist").trim() || "Artist";
        const art = String(item?.artwork?.["480x480"] || item?.artwork?.["150x150"] || "").trim();
        const streamUrl = `${host}/v1/tracks/${encodeURIComponent(id)}/stream?app_name=TalkStranges`;
        tracks.push({
          trackId: `trk_aud_${id}_${randomHex(4)}`,
          sourceType: "PREVIEW",
          title: title.slice(0, 140),
          artist: `${artist} · ${formatTrackSecLabel(dur)} · Full Track`.slice(0, 110),
          mediaRef: streamUrl,
          thumbnailUrl: /^https:\/\//i.test(art) ? art : "",
        });
      }
      if (tracks.length > 0) return tracks;
    } catch {
      // failover to next Audius discovery host
    }
  }
  return [];
}

async function fetchHearthisFullTracksWeb(encodedQuery) {
  try {
    const payload = await fetchJsonWithTimeout(
      `https://api-v2.hearthis.at/search/?t=${encodedQuery}&page=1&count=14`,
      5500
    );
    const items = Array.isArray(payload) ? payload : [];
    const tracks = [];
    for (const item of items) {
      const streamUrl = String(item?.stream_url || "").trim();
      const title = String(item?.title || "").trim();
      const dur = Number(item?.duration || 0);
      if (!/^https:\/\//i.test(streamUrl) || !title || dur < 45) continue;
      const artist = String(item?.user?.username || "Artist").trim() || "Artist";
      const art = String(item?.artwork_url || item?.thumb || "").trim();
      tracks.push({
        trackId: `trk_ht_${item?.id || randomHex(5)}`,
        sourceType: "PREVIEW",
        title: title.slice(0, 140),
        artist: `${artist} · ${formatTrackSecLabel(dur)} · Full Track`.slice(0, 110),
        mediaRef: streamUrl,
        thumbnailUrl: /^https:\/\//i.test(art) ? art : "",
      });
    }
    return tracks;
  } catch {
    return [];
  }
}

async function searchFullAudioTracksWeb(rawQuery) {
  const q = String(rawQuery || "").trim();
  if (!q) return [];
  const encoded = encodeURIComponent(q);

  const [audiusTracks, hearthisTracks] = await Promise.all([
    fetchAudiusFullTracksWeb(encoded),
    fetchHearthisFullTracksWeb(encoded),
  ]);

  const combined = [];
  const seen = new Set();
  for (const tr of [...audiusTracks, ...hearthisTracks]) {
    if (!seen.has(tr.mediaRef)) {
      seen.add(tr.mediaRef);
      combined.push(tr);
    }
    if (combined.length >= 20) break;
  }
  return combined;
}

// ============================================================================
// 3. SECURE WEB STORAGE VAULT (Non-Extractable AES-256-GCM Key + IndexedDB)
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
    const initialText = room.isGroup
      ? `Joined circle · ${room.title || "Group Circle"}`
      : "Connected · Say hi!";
    const enc = await this.encryptField(initialText);
    const record = {
      roomId: room.id,
      returnCode: room.reconnectCode,
      isGroup: Boolean(room.isGroup),
      groupTitle: String(room.title || ""),
      maxMembers: Number(room.maxMembers || 2),
      peakMembers: Number(room.peakMembers || (room.isGroup ? Math.max(1, room.members?.size || 1) : 2)),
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
    const replyEnc =
      msg.replyTo && msg.replyTo.text
        ? await this.encryptField(
            JSON.stringify({
              id: String(msg.replyTo.id || ""),
              text: String(msg.replyTo.text || "").slice(0, 180),
              senderId: String(msg.replyTo.senderId || ""),
              senderAlias: String(msg.replyTo.senderAlias || ""),
            })
          )
        : null;
    const prefix =
      room.isGroup && !msg.isMine && msg.senderAlias ? `${msg.senderAlias}: ` : "";
    const readablePreview = `${prefix}${humanPreviewFor(msg.kind, msg.text)}`.slice(0, 140);
    const prevEnc = await this.encryptField(readablePreview);
    await new Promise((resolve, reject) => {
      const tx = db.transaction(["messages", "sessions"], "readwrite");
      tx.objectStore("messages").put({
        id: msg.id,
        roomId: room.id,
        senderId: msg.senderId,
        senderAlias: String(msg.senderAlias || ""),
        senderColorIndex: Number(
          Number.isFinite(msg.senderColorIndex)
            ? msg.senderColorIndex
            : colorIndexForAnonId(msg.senderId)
        ),
        mentions: Array.isArray(msg.mentions) ? msg.mentions.slice(0, 12) : [],
        isMine: Boolean(msg.isMine),
        kind: msg.kind,
        encryptedBody: bodyEnc.ct,
        bodyIv: bodyEnc.iv,
        encryptedReply: replyEnc ? replyEnc.ct : null,
        replyIv: replyEnc ? replyEnc.iv : null,
        ts: msg.ts,
      });
      const sessStore = tx.objectStore("sessions");
      const getReq = sessStore.get(room.id);
      getReq.onsuccess = () => {
        const base = getReq.result || {
          roomId: room.id,
          returnCode: room.reconnectCode,
          isGroup: Boolean(room.isGroup),
          groupTitle: String(room.title || ""),
          maxMembers: Number(room.maxMembers || 2),
          peakMembers: Number(room.peakMembers || 1),
          region: room.region,
          language: room.language,
          topic: room.topic,
          startedAt: room.createdAt,
        };
        base.isGroup = Boolean(room.isGroup || base.isGroup);
        base.groupTitle = String(room.title || base.groupTitle || "");
        base.peakMembers = Math.max(
          Number(base.peakMembers || 1),
          Number(room.peakMembers || (room.members ? room.members.size : 1))
        );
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

  async updateSessionEnd(roomId, durationSeconds, messageCount, lastText, lastKind = "TEXT", peakMembers = null) {
    const db = await this.openDb();
    const cleanPreview = humanPreviewFor(lastKind, lastText) || "Session ended";
    const prevEnc = await this.encryptField(cleanPreview.slice(0, 140));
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
          if (peakMembers !== null) {
            rec.peakMembers = Math.max(Number(rec.peakMembers || 1), Number(peakMembers));
          }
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
        isGroup: Boolean(item.isGroup),
        groupTitle: String(item.groupTitle || ""),
        peakMembers: Number(item.peakMembers || (item.isGroup ? 1 : 2)),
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
      let replyTo = null;
      if (m.encryptedReply && m.replyIv) {
        try {
          const decReply = await this.decryptField(m.encryptedReply, m.replyIv);
          const parsed = JSON.parse(decReply);
          if (parsed && parsed.text) {
            replyTo = {
              id: String(parsed.id || ""),
              text: String(parsed.text),
              senderId: String(parsed.senderId || ""),
              senderAlias: String(parsed.senderAlias || ""),
            };
          }
        } catch {}
      }
      out.push({
        id: m.id,
        roomId: m.roomId,
        senderId: m.senderId,
        senderAlias: String(m.senderAlias || ""),
        senderColorIndex: Number(
          Number.isFinite(m.senderColorIndex)
            ? m.senderColorIndex
            : colorIndexForAnonId(m.senderId)
        ),
        mentions: Array.isArray(m.mentions) ? m.mentions : [],
        isMine: m.isMine,
        kind: m.kind,
        ts: m.ts,
        text: await this.decryptField(m.encryptedBody, m.bodyIv),
        replyTo,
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
// 4. MQTT v3.1.1 OVER WEBSOCKET CLIENT (100% Wire-Compatible with Android APK)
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
// 5. APPLICATION STATE & SHARED RITUALS CONTROLLER
// ============================================================================
const vault = new SecureWebVault();
const ambientAudio = new WebAmbientAudioEngine();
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

// Live Shared Rituals State (RAM only until revealed/pinned)
let activeBlindCards = [];
let activeTrustCapsules = [];
let sentBlindReveals = new Set();
let sentCapsuleOpens = new Set();
let respondingBlindCardId = null;
let blindPromptCursor = 0;
let unlockingCapsuleId = null;

let sketchStrokes = [];
let peerSketchOpen = false;
let peerSketchCursor = null;
let selectedSketchInk = "INK";
let selectedSketchWidth = "FINE";
let drawingStroke = null;
let lastStrokeEmitMs = 0;

let activeAmbientSound = "NONE";
let isAmbientMutedLocally = false;

let sharedMusic = {
  activeTrack: null,
  isPlaying: false,
  anchorPositionSec: 0,
  anchorEpochMs: 0,
  initiatedByMe: false,
  hasJoinedListening: false,
  peerListening: false,
  inviteDismissedForTrackId: null,
  isLocallyMuted: false,
  isExpanded: false,
  embedErrorCode: null,
};

let activeMusicDeckTab = "youtube";
let selectedRadioQuickTag = "";
let ytResultsCache = [];
let radioResultsCache = CURATED_RADIO_STATIONS;
let songResultsCache = [];
let isMusicSearching = false;
const attemptedWebEmbedFallbacks = new Set();

const musicController = new WebMusicController({
  onUserYtStateChange: (playing, posSec) => handleLocalYouTubeStateChange(playing, posSec),
  onYtEmbedError: async (code) => {
    const blocked = sharedMusic.activeTrack;
    if (!blocked || blocked.sourceType !== "YOUTUBE") return;
    const isRestriction = code === 101 || code === 150;
    const canAutoHeal =
      isRestriction &&
      (sharedMusic.initiatedByMe || !sharedMusic.peerListening) &&
      !attemptedWebEmbedFallbacks.has(blocked.mediaRef);

    if (canAutoHeal) {
      attemptedWebEmbedFallbacks.add(blocked.mediaRef);
      const alt = await findPlayableYouTubeAlternativeWeb(blocked);
      if (alt && sharedMusic.activeTrack?.mediaRef === blocked.mediaRef) {
        attemptedWebEmbedFallbacks.add(alt.mediaRef);
        await cueSharedTrack(alt, false);
        showToast("Switched to playable full-song audio version");
        return;
      }
    }

    sharedMusic.embedErrorCode = code;
    sharedMusic.isPlaying = false;
    refreshAmbientDucking();
    renderNowPlayingBar();
  },
  onYtMetaResolved: (videoId, title, author) => {
    const cur = sharedMusic.activeTrack;
    if (!cur || cur.sourceType !== "YOUTUBE" || cur.mediaRef !== videoId) return;
    if (cur.title === "YouTube Music Session" && title) {
      cur.title = String(title).slice(0, 150);
      if (author) cur.artist = String(author).slice(0, 110);
      renderNowPlayingBar();
    }
  },
  onPreviewEnded: () => {
    if (sharedMusic.activeTrack?.sourceType === "PREVIEW") {
      sharedMusic.isPlaying = false;
      sharedMusic.anchorPositionSec = 0;
      sharedMusic.anchorEpochMs = Date.now();
      refreshAmbientDucking();
      renderNowPlayingBar();
    }
  },
});

let searchSeconds = 0;
let chatSeconds = 0;
let clockInterval = null;
let typingTimeout = null;
let lastTypingSent = false;
let activeIcebreakerPack = "Bangla";
let selectedReportReason = "HARASSMENT";

// Reply, Instagram-Style Seen Receipts, Web Notifications & Notification Sounds State
const BASE_DOCUMENT_TITLE =
  document.title || "TalkStrangers — Free Anonymous 1-on-1 Stranger Chat & Shared Music Room";
let activeReplyTarget = null; // { id, text, senderId, senderAlias, isMine }
let peerLastSeenTs = 0;
let peerLastSeenMsgId = "";
let peerSeenAtMs = 0;
let myLastAckedIncomingTs = 0;
let lastGroupSeenEmitMs = 0;
let unreadBackgroundCount = 0;

// Group Strangers Circles State
const publicGroupsDirectory = new Map(); // roomId -> GroupSummary
let directoryPruneTimer = null;
let pendingGroupJoin = null; // { reqId, mode, roomId, groupCode, hostId, retryTimer, timeoutTimer }
let quickJoinScanTimer = null;
let groupHeartbeatTimer = null;
let activeHostedCodeTopic = null;
let acceptedJoinReqCache = new Map(); // reqId -> timestamp
let groupSeenByPeer = new Map(); // peerId -> { alias, seenUpToTs, seenAt }
let groupTypingPeers = new Map(); // peerId -> { alias, expiresAt }
let groupMusicListeners = new Set(); // peerIds actively joined to shared listening
let createGroupFormState = {
  isPublic: true,
  maxMembers: 8,
  topic: "ANY",
};
let reportOverridePeer = null; // { peerId, alias } when reporting from Group Members sheet

class WebNotificationSoundEngine {
  constructor() {
    this.ctx = null;
    this.lastIncomingToneMs = 0;
  }

  ensureCtx() {
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return null;
      this.ctx = new AudioCtx();
    }
    if (this.ctx.state === "suspended") {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  unlock() {
    this.ensureCtx();
  }

  playToneStep(ctx, freq, startOffset, duration, peakGain, type = "sine") {
    const now = ctx.currentTime + startOffset;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freq, now);
    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.exponentialRampToValueAtTime(peakGain, now + 0.012);
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + duration + 0.02);
  }

  playIncomingMessage(isBackground = false) {
    if (!prefs?.soundEnabled) return;
    const nowMs = Date.now();
    if (nowMs - this.lastIncomingToneMs < 650) return;
    this.lastIncomingToneMs = nowMs;
    const ctx = this.ensureCtx();
    if (!ctx) return;
    const vol = isBackground ? 0.14 : 0.085;
    // Warm modern 2-note glass marimba chime (D5 -> A5)
    this.playToneStep(ctx, 587.33, 0, 0.12, vol, "sine");
    this.playToneStep(ctx, 880.0, 0.065, 0.18, vol * 1.1, "triangle");
  }

  playOutgoingSent() {
    if (!prefs?.soundEnabled) return;
    const ctx = this.ensureCtx();
    if (!ctx) return;
    // Subtle soft air pop on send
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = "sine";
    osc.frequency.setValueAtTime(380, now);
    osc.frequency.exponentialRampToValueAtTime(540, now + 0.045);
    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.exponentialRampToValueAtTime(0.032, now + 0.008);
    gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.055);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.065);
  }

  playMatchFound() {
    if (!prefs?.soundEnabled) return;
    const ctx = this.ensureCtx();
    if (!ctx) return;
    // Warm rising chord (C5 -> E5 -> G5 -> C6)
    this.playToneStep(ctx, 523.25, 0, 0.13, 0.095, "sine");
    this.playToneStep(ctx, 659.25, 0.06, 0.14, 0.105, "sine");
    this.playToneStep(ctx, 783.99, 0.12, 0.16, 0.115, "triangle");
    this.playToneStep(ctx, 1046.5, 0.18, 0.24, 0.11, "sine");
  }

  playPttChirp(keyDown = true) {
    if (!prefs.soundEnabled) return;
    const ctx = this.ensureCtx();
    if (!ctx) return;
    if (keyDown) {
      this.playToneStep(ctx, 540, 0, 0.045, 0.045, "sine");
      this.playToneStep(ctx, 720, 0.03, 0.05, 0.04, "sine");
    } else {
      this.playToneStep(ctx, 620, 0, 0.045, 0.035, "sine");
    }
  }
}

const notifSounds = new WebNotificationSoundEngine();

// ============================================================================
// 5B. GROUP CIRCLE VOICE ENGINE (IMA-ADPCM 4-BIT CODEC + PITCH DISGUISE + WEBRTC P2P + RELAY)
// ============================================================================
const MAX_GROUP_VOICE_SPEAKERS = 6;
const VOICE_RELAY_SAMPLE_RATE = 12000;
const VOICE_RELAY_FRAME_SAMPLES = 720; // 60ms @ 12000 Hz
const VOICE_RELAY_FRAME_BYTES = 364; // 4-byte sync header + 360 ADPCM nibble bytes
const VOICE_DUCK_HOLD_MS = 650;

const VOICE_PITCH_RATIOS = {
  NATURAL: 1.0,
  VELVET_LOW: 0.84,
  MIST_HIGH: 1.18,
};

const IMA_INDEX_TABLE = new Int8Array([
  -1, -1, -1, -1, 2, 4, 6, 8,
  -1, -1, -1, -1, 2, 4, 6, 8,
]);

const IMA_STEP_TABLE = new Int16Array([
  7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
  19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
  50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
  130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
  337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
  876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
  2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
  5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
  15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
]);

function encodeImaAdpcmFrame(pcmSamples, encState) {
  let predictor = encState.predictor | 0;
  let stepIndex = Math.max(0, Math.min(88, encState.stepIndex | 0));
  const out = new Uint8Array(VOICE_RELAY_FRAME_BYTES);
  out[0] = predictor & 0xff;
  out[1] = (predictor >> 8) & 0xff;
  out[2] = stepIndex & 0xff;
  out[3] = 0;

  let packedByte = 0;
  for (let i = 0; i < VOICE_RELAY_FRAME_SAMPLES; i++) {
    const sample = pcmSamples[i] | 0;
    const step = IMA_STEP_TABLE[stepIndex];
    let diff = sample - predictor;
    let code = 0;
    if (diff < 0) {
      code = 8;
      diff = -diff;
    }
    let vpdiff = step >> 3;
    if (diff >= step) {
      code |= 4;
      diff -= step;
      vpdiff += step;
    }
    const halfStep = step >> 1;
    if (diff >= halfStep) {
      code |= 2;
      diff -= halfStep;
      vpdiff += halfStep;
    }
    const quarterStep = step >> 2;
    if (diff >= quarterStep) {
      code |= 1;
      vpdiff += quarterStep;
    }
    if ((code & 8) !== 0) predictor -= vpdiff;
    else predictor += vpdiff;

    if (predictor > 32767) predictor = 32767;
    else if (predictor < -32768) predictor = -32768;

    stepIndex += IMA_INDEX_TABLE[code];
    if (stepIndex < 0) stepIndex = 0;
    else if (stepIndex > 88) stepIndex = 88;

    if ((i & 1) === 0) {
      packedByte = code & 0x0f;
    } else {
      out[4 + (i >> 1)] = packedByte | ((code & 0x0f) << 4);
    }
  }
  encState.predictor = predictor;
  encState.stepIndex = stepIndex;
  return out;
}

function decodeImaAdpcmFrame(bytes) {
  if (!bytes || bytes.length < VOICE_RELAY_FRAME_BYTES) return null;
  let predictor = (bytes[0] | (bytes[1] << 8));
  if (predictor & 0x8000) predictor -= 0x10000;
  let stepIndex = Math.max(0, Math.min(88, bytes[2] & 0xff));
  const out = new Float32Array(VOICE_RELAY_FRAME_SAMPLES);
  let sumSq = 0;

  for (let i = 0; i < VOICE_RELAY_FRAME_SAMPLES; i++) {
    const rawByte = bytes[4 + (i >> 1)];
    const code = (i & 1) === 0 ? (rawByte & 0x0f) : ((rawByte >> 4) & 0x0f);
    const step = IMA_STEP_TABLE[stepIndex];
    let vpdiff = step >> 3;
    if ((code & 4) !== 0) vpdiff += step;
    if ((code & 2) !== 0) vpdiff += step >> 1;
    if ((code & 1) !== 0) vpdiff += step >> 2;

    if ((code & 8) !== 0) predictor -= vpdiff;
    else predictor += vpdiff;

    if (predictor > 32767) predictor = 32767;
    else if (predictor < -32768) predictor = -32768;

    stepIndex += IMA_INDEX_TABLE[code];
    if (stepIndex < 0) stepIndex = 0;
    else if (stepIndex > 88) stepIndex = 88;

    const norm = predictor / 32768;
    out[i] = norm;
    sumSq += norm * norm;
  }
  const rms = Math.sqrt(sumSq / VOICE_RELAY_FRAME_SAMPLES);
  return { samples: out, rms };
}

class GranularPitchDisguiseProcessor {
  constructor(sampleRate) {
    this.sampleRate = sampleRate || 48000;
    this.grainSize = Math.max(256, Math.round(this.sampleRate * 0.036));
    this.bufLen = this.grainSize * 4;
    this.ring = new Float32Array(this.bufLen);
    this.writePos = 0;
    this.phasor = 0;
  }

  reset() {
    this.ring.fill(0);
    this.writePos = 0;
    this.phasor = 0;
  }

  readInterpolated(delaySamples) {
    let pos = this.writePos - 1 - delaySamples;
    while (pos < 0) pos += this.bufLen;
    const idx0 = Math.floor(pos) % this.bufLen;
    const idx1 = (idx0 + 1) % this.bufLen;
    const frac = pos - Math.floor(pos);
    return this.ring[idx0] * (1 - frac) + this.ring[idx1] * frac;
  }

  processBlock(input, output, ratio) {
    const n = input.length;
    if (Math.abs(ratio - 1.0) < 0.005) {
      for (let i = 0; i < n; i++) {
        const s = input[i];
        this.ring[this.writePos] = s;
        this.writePos = (this.writePos + 1) % this.bufLen;
        output[i] = s;
      }
      return;
    }

    const delta = (1.0 - ratio) / this.grainSize;
    const twoPi = Math.PI * 2;
    for (let i = 0; i < n; i++) {
      this.ring[this.writePos] = input[i];
      const delayA = this.phasor * this.grainSize;
      const phaseB = (this.phasor + 0.5) >= 1.0 ? (this.phasor - 0.5) : (this.phasor + 0.5);
      const delayB = phaseB * this.grainSize;

      const sA = this.readInterpolated(delayA);
      const sB = this.readInterpolated(delayB);
      const wA = 0.5 - 0.5 * Math.cos(twoPi * this.phasor);
      const wB = 1.0 - wA;
      output[i] = sA * wA + sB * wB;

      this.writePos = (this.writePos + 1) % this.bufLen;
      this.phasor += delta;
      this.phasor -= Math.floor(this.phasor);
    }
  }
}

/**
 * Real-time STFT Spectral Wiener Noise Suppressor + Multi-Feature Human Voice Classifier for Web Audio.
 * Isolates human vocal harmonics (135–3450 Hz) while suppressing stationary fans/hum/hiss by ~28 dB
 * and rejecting 1-hop transient keyboard/mouse clicks.
 */
class WebHumanVoiceIsolator {
  constructor(sampleRate) {
    this.sampleRate = sampleRate || 48000;
    this.fftSize = this.sampleRate > 24000 ? 512 : 256;
    this.hopSize = this.fftSize >> 1;
    this.numBins = (this.fftSize >> 1) + 1;
    const bits = Math.round(Math.log2(this.fftSize));

    // COLA sine window: sin^2 + cos^2 === 1 across 50% overlap
    this.window = new Float32Array(this.fftSize);
    for (let i = 0; i < this.fftSize; i++) {
      this.window[i] = Math.sin((Math.PI * (i + 0.5)) / this.fftSize);
    }

    this.bitRev = new Int32Array(this.fftSize);
    for (let i = 0; i < this.fftSize; i++) {
      let x = i;
      let r = 0;
      for (let b = 0; b < bits; b++) {
        r = (r << 1) | (x & 1);
        x >>>= 1;
      }
      this.bitRev[i] = r;
    }

    this.fifoCap = 8192;
    this.inRing = new Float32Array(this.fifoCap);
    this.inRead = 0;
    this.inWrite = 0;
    this.inCount = 0;

    this.outRing = new Float32Array(this.fifoCap);
    this.outRead = 0;
    this.outWrite = 0;
    this.outCount = 0;

    this.analysisFrame = new Float32Array(this.fftSize);
    this.olaAccum = new Float32Array(this.fftSize);
    this.fftRe = new Float32Array(this.fftSize);
    this.fftIm = new Float32Array(this.fftSize);

    this.binPower = new Float32Array(this.numBins);
    this.noisePsd = new Float32Array(this.numBins).fill(1.5e-5);
    this.minWindowPsd = new Float32Array(this.numBins).fill(1.5e-5);
    this.prevGain = new Float32Array(this.numBins).fill(1.0);
    this.prevPostSnr = new Float32Array(this.numBins);
    this.rawGain = new Float32Array(this.numBins);
    this.smoothGain = new Float32Array(this.numBins);

    const binHz = this.sampleRate / this.fftSize;
    this.subCutoffBin = Math.max(1, Math.round(110 / binHz));
    this.speechLowBin = Math.max(2, Math.round(135 / binHz));
    this.voicedHighBin = Math.min(this.numBins - 2, Math.round(1350 / binHz));
    this.speechHighBin = Math.min(this.numBins - 2, Math.round(3450 / binHz));
    this.highCutoffBin = Math.min(this.numBins - 1, Math.round(4300 / binHz));

    this.hopCounter = 0;
    this.minTrackCounter = 0;
    this.consecutiveVoiceHops = 0;
    this.speechHangoverHops = 0;
    this.gateEnvelope = 0;
    this.voiceConfidence = 0;
    this.agcGain = 1.0;
  }

  reset() {
    this.inRing.fill(0);
    this.outRing.fill(0);
    this.analysisFrame.fill(0);
    this.olaAccum.fill(0);
    this.inRead = 0;
    this.inWrite = 0;
    this.inCount = 0;
    this.outRead = 0;
    this.outWrite = 0;
    this.outCount = 0;
    this.noisePsd.fill(1.5e-5);
    this.minWindowPsd.fill(1.5e-5);
    this.prevGain.fill(1.0);
    this.prevPostSnr.fill(0);
    this.hopCounter = 0;
    this.minTrackCounter = 0;
    this.consecutiveVoiceHops = 0;
    this.speechHangoverHops = 0;
    this.gateEnvelope = 0;
    this.voiceConfidence = 0;
    this.agcGain = 1.0;
  }

  calibratePassive(input) {
    // Passively update noise floor while PTT button is unpressed without emitting audio
    for (let i = 0; i < input.length; i++) {
      if (this.inCount < this.fifoCap) {
        this.inRing[this.inWrite] = input[i];
        this.inWrite = (this.inWrite + 1) % this.fifoCap;
        this.inCount++;
      }
    }
    while (this.inCount >= this.hopSize) {
      this.analysisFrame.copyWithin(0, this.hopSize);
      for (let i = 0; i < this.hopSize; i++) {
        this.analysisFrame[this.hopSize + i] = this.inRing[this.inRead];
        this.inRead = (this.inRead + 1) % this.fifoCap;
      }
      this.inCount -= this.hopSize;
      this.processHop(false, true);
    }
    this.outRead = 0;
    this.outWrite = 0;
    this.outCount = 0;
  }

  processBlock(input, output, isPushToTalk) {
    const n = input.length;
    for (let i = 0; i < n; i++) {
      if (this.inCount < this.fifoCap) {
        this.inRing[this.inWrite] = input[i];
        this.inWrite = (this.inWrite + 1) % this.fifoCap;
        this.inCount++;
      }
    }

    while (this.inCount >= this.hopSize) {
      this.analysisFrame.copyWithin(0, this.hopSize);
      for (let i = 0; i < this.hopSize; i++) {
        this.analysisFrame[this.hopSize + i] = this.inRing[this.inRead];
        this.inRead = (this.inRead + 1) % this.fifoCap;
      }
      this.inCount -= this.hopSize;
      this.processHop(isPushToTalk, false);
    }

    let sumSq = 0;
    for (let i = 0; i < n; i++) {
      let s = 0;
      if (this.outCount > 0) {
        s = this.outRing[this.outRead];
        this.outRead = (this.outRead + 1) % this.fifoCap;
        this.outCount--;
      }
      const ax = Math.abs(s);
      if (ax > 0.82) {
        const excess = ax - 0.82;
        s = Math.sign(s) * (0.82 + (0.17 * excess) / (0.17 + excess));
      }
      output[i] = s;
      sumSq += s * s;
    }

    const cleanRms = Math.sqrt(sumSq / Math.max(1, n));
    const speechActive =
      (this.speechHangoverHops > 0 || (isPushToTalk && this.voiceConfidence >= 0.32)) &&
      cleanRms >= 0.0028;

    return {
      isHumanSpeech: speechActive,
      cleanRms,
      voiceConfidence: this.voiceConfidence,
    };
  }

  processHop(isPushToTalk, passiveCalibrationOnly) {
    this.hopCounter++;
    const N = this.fftSize;
    for (let i = 0; i < N; i++) {
      this.fftRe[i] = this.analysisFrame[i] * this.window[i];
      this.fftIm[i] = 0;
    }
    this.fftInPlace(this.fftRe, this.fftIm, false);

    let subEnergy = 0;
    let speechEnergy = 0;
    let highEnergy = 0;
    let logSum = 0;
    let arithSum = 0;
    let maxSpeechBinPower = 0;
    const speechBinCount = Math.max(1, this.speechHighBin - this.speechLowBin + 1);

    for (let k = 0; k < this.numBins; k++) {
      const re = this.fftRe[k];
      const im = this.fftIm[k];
      const p = re * re + im * im + 1e-11;
      this.binPower[k] = p;
      if (k <= this.subCutoffBin) {
        subEnergy += p;
      } else if (k >= this.speechLowBin && k <= this.speechHighBin) {
        speechEnergy += p;
        if (p > maxSpeechBinPower) maxSpeechBinPower = p;
        logSum += Math.log(p);
        arithSum += p;
      } else if (k > this.speechHighBin) {
        highEnergy += p;
      }
    }

    const totalEnergy = subEnergy + speechEnergy + highEnergy + 1e-10;
    const vocalBandRatio = speechEnergy / totalEnergy;
    const meanSpeechPower = arithSum / speechBinCount + 1e-11;
    const geomSpeechPower = Math.exp(logSum / speechBinCount);
    const spectralFlatness = Math.max(0, Math.min(1, geomSpeechPower / meanSpeechPower));
    const harmonicCrest = maxSpeechBinPower / meanSpeechPower;
    const frameSpeechRms = Math.sqrt(speechEnergy / (N * 0.5));

    if (this.hopCounter <= 8 && spectralFlatness > 0.36 && harmonicCrest < 5.2) {
      const initAlpha = this.hopCounter === 1 ? 1.0 : 0.35;
      for (let k = 0; k < this.numBins; k++) {
        this.noisePsd[k] = (1 - initAlpha) * this.noisePsd[k] + initAlpha * this.binPower[k];
        this.minWindowPsd[k] = this.noisePsd[k];
      }
    }

    let excessSpeechPower = 0;
    let speechNoisePower = 0;
    let maxVoicedBinSnr = 0;
    for (let k = this.speechLowBin; k <= this.speechHighBin; k++) {
      const nPsd = this.noisePsd[k] + 1e-10;
      speechNoisePower += nPsd;
      const diff = this.binPower[k] - nPsd;
      if (diff > 0) excessSpeechPower += diff;
      if (k <= this.voicedHighBin) {
        const binSnr = this.binPower[k] / nPsd;
        if (binSnr > maxVoicedBinSnr) maxVoicedBinSnr = binSnr;
      }
    }
    const avgSpeechSnr = excessSpeechPower / (speechNoisePower + 1e-9);

    const hasVocalHarmonics =
      (spectralFlatness < 0.48 && harmonicCrest >= 2.85) ||
      harmonicCrest >= 5.0 ||
      (maxVoicedBinSnr >= 7.5 && spectralFlatness < 0.58);

    const hasSpeechSnr = avgSpeechSnr >= 1.25 || maxVoicedBinSnr >= 5.2;
    const rawHumanVoiceHop =
      frameSpeechRms >= 0.0036 &&
      vocalBandRatio >= 0.56 &&
      hasSpeechSnr &&
      hasVocalHarmonics;

    const targetConf = rawHumanVoiceHop ? Math.min(1, Math.max(0.35, avgSpeechSnr / 4.5)) : 0;
    this.voiceConfidence = this.voiceConfidence * 0.65 + targetConf * 0.35;

    if (!passiveCalibrationOnly) {
      if (rawHumanVoiceHop) {
        this.consecutiveVoiceHops = Math.min(50, this.consecutiveVoiceHops + 1);
        if (this.consecutiveVoiceHops >= 2 || this.speechHangoverHops > 0) {
          this.speechHangoverHops = isPushToTalk ? 14 : 24;
        }
      } else {
        this.consecutiveVoiceHops = 0;
        if (this.speechHangoverHops > 0) this.speechHangoverHops--;
      }
    }

    this.minTrackCounter++;
    for (let k = 0; k < this.numBins; k++) {
      const p = this.binPower[k];
      if (p < this.minWindowPsd[k]) this.minWindowPsd[k] = p;
      if (!rawHumanVoiceHop) {
        const alpha = spectralFlatness > 0.45 ? 0.12 : 0.06;
        this.noisePsd[k] = Math.max(1e-8, Math.min(0.25, (1 - alpha) * this.noisePsd[k] + alpha * p));
      } else if (p < this.noisePsd[k]) {
        this.noisePsd[k] = Math.max(1e-8, 0.85 * this.noisePsd[k] + 0.15 * p);
      }
    }
    if (this.minTrackCounter >= 60) {
      this.minTrackCounter = 0;
      for (let k = 0; k < this.numBins; k++) {
        const floorEst = Math.max(1e-8, Math.min(0.25, this.minWindowPsd[k] * 1.45));
        if (floorEst < this.noisePsd[k] || !rawHumanVoiceHop) {
          this.noisePsd[k] = 0.7 * this.noisePsd[k] + 0.3 * floorEst;
        }
        this.minWindowPsd[k] = this.binPower[k];
      }
    }

    if (passiveCalibrationOnly) return;

    const voiceGateActive = this.speechHangoverHops > 0;
    const targetEnvelope = voiceGateActive ? 1.0 : isPushToTalk ? 0.04 : 0.0;
    this.gateEnvelope =
      targetEnvelope > this.gateEnvelope
        ? this.gateEnvelope * 0.35 + targetEnvelope * 0.65
        : this.gateEnvelope * 0.8 + targetEnvelope * 0.2;

    const spectralFloor = voiceGateActive ? 0.035 : 0.015;
    for (let k = 0; k < this.numBins; k++) {
      if (k < this.subCutoffBin || k > this.highCutoffBin) {
        this.rawGain[k] = 0;
        this.prevPostSnr[k] = 0;
        this.prevGain[k] = 0.02;
        continue;
      }
      const overSub = k >= this.speechLowBin && k <= this.speechHighBin ? 1.65 : 2.5;
      const effNoise = this.noisePsd[k] * overSub + 1e-10;
      const postSnr = Math.max(this.binPower[k] / effNoise - 1.0, 0);
      const ddPrior =
        0.84 * (this.prevGain[k] * this.prevGain[k] * this.prevPostSnr[k]) + 0.16 * postSnr;
      let g = ddPrior / (1.0 + ddPrior);
      if (ddPrior < 0.9) g *= ddPrior / 0.9;
      g = Math.max(spectralFloor, Math.min(1.0, g));
      this.prevPostSnr[k] = postSnr;
      this.prevGain[k] = g;
      this.rawGain[k] = g * this.gateEnvelope;
    }

    this.smoothGain[0] = this.rawGain[0];
    this.smoothGain[this.numBins - 1] = this.rawGain[this.numBins - 1];
    for (let k = 1; k < this.numBins - 1; k++) {
      this.smoothGain[k] =
        0.25 * this.rawGain[k - 1] + 0.5 * this.rawGain[k] + 0.25 * this.rawGain[k + 1];
    }

    if (rawHumanVoiceHop && frameSpeechRms >= 0.008 && frameSpeechRms <= 0.14) {
      const desiredAgc = Math.min(2.1, Math.max(1.0, 0.13 / frameSpeechRms));
      this.agcGain = this.agcGain * 0.9 + desiredAgc * 0.1;
    } else if (!voiceGateActive) {
      this.agcGain = this.agcGain * 0.92 + 0.08;
    }

    this.fftRe[0] *= this.smoothGain[0];
    this.fftIm[0] = 0;
    const nyq = N >> 1;
    this.fftRe[nyq] *= this.smoothGain[nyq];
    this.fftIm[nyq] = 0;

    for (let k = 1; k < nyq; k++) {
      const g = Math.min(2.2, this.smoothGain[k] * this.agcGain);
      this.fftRe[k] *= g;
      this.fftIm[k] *= g;
      const mirror = N - k;
      this.fftRe[mirror] *= g;
      this.fftIm[mirror] *= g;
    }

    this.fftInPlace(this.fftRe, this.fftIm, true);

    for (let i = 0; i < N; i++) {
      this.olaAccum[i] += this.fftRe[i] * this.window[i];
    }
    for (let i = 0; i < this.hopSize; i++) {
      if (this.outCount < this.fifoCap) {
        this.outRing[this.outWrite] = this.olaAccum[i];
        this.outWrite = (this.outWrite + 1) % this.fifoCap;
        this.outCount++;
      }
    }
    this.olaAccum.copyWithin(0, this.hopSize);
    this.olaAccum.fill(0, this.hopSize);
  }

  fftInPlace(re, im, inverse) {
    const n = re.length;
    for (let i = 0; i < n; i++) {
      const j = this.bitRev[i];
      if (j > i) {
        const tr = re[i];
        re[i] = re[j];
        re[j] = tr;
        const ti = im[i];
        im[i] = im[j];
        im[j] = ti;
      }
    }
    const sign = inverse ? 1 : -1;
    for (let len = 2; len <= n; len <<= 1) {
      const half = len >> 1;
      const angle = (sign * 2 * Math.PI) / len;
      const wLenRe = Math.cos(angle);
      const wLenIm = Math.sin(angle);
      for (let i = 0; i < n; i += len) {
        let wRe = 1;
        let wIm = 0;
        for (let j = 0; j < half; j++) {
          const uIdx = i + j;
          const vIdx = uIdx + half;
          const vr = re[vIdx] * wRe - im[vIdx] * wIm;
          const vi = re[vIdx] * wIm + im[vIdx] * wRe;
          re[vIdx] = re[uIdx] - vr;
          im[vIdx] = im[uIdx] - vi;
          re[uIdx] += vr;
          im[uIdx] += vi;
          const nextWRe = wRe * wLenRe - wIm * wLenIm;
          wIm = wRe * wLenIm + wIm * wLenRe;
          wRe = nextWRe;
        }
      }
    }
    if (inverse) {
      const invN = 1 / n;
      for (let i = 0; i < n; i++) {
        re[i] *= invN;
        im[i] *= invN;
      }
    }
  }
}

const RTC_ICE_CONFIG = {
  iceServers: [
    { urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] },
  ],
};

let groupVoice = {
  inVoice: false,
  myRole: "LISTENER", // "LISTENER" | "SPEAKER"
  myMicMode: "MUTED", // "MUTED" | "OPEN_MIC" | "PUSH_TO_TALK"
  isPttPressed: false,
  pttReleaseHoldUntilMs: 0,
  myPitchPreset: "NATURAL", // "NATURAL" | "VELVET_LOW" | "MIST_HIGH"
  cleanAudioEnabled: true,
  isDeafened: false,
  selectedSinkId: "",
  mutedByHost: false,
  myAudioLevel: 0,
  mySpeakingUntilMs: 0,
  lastSpeakingBroadcast: false,
  lastVoiceDuckUntilMs: 0,
  isDuckingApplied: false,
  relaySeq: 0,
  subscribedVoiceTopic: null,
  participants: new Map(), // anonId -> { anonId, alias, colorIndex, role, micMode, pitchPreset, speaking, audioLevel, speakingUntilMs, mutedByHost, transport, updatedAtMs }
  localPeerVolumes: new Map(), // anonId -> 0.0 .. 1.5 (default 1.0)
  locallyMutedPeers: new Set(),
};

class WebGroupVoiceEngine {
  constructor() {
    this.ctx = null;
    this.masterOutGain = null;
    this.sinkDest = null;
    this.sinkAudioEl = null;

    this.micStream = null;
    this.micSource = null;
    this.highpassNode = null;
    this.lowpassNode = null;
    this.dspNode = null;
    this.rtcOutDest = null;
    this.silentTapGain = null;
    this.voiceIsolator = null;
    this.isolatedScratch = new Float32Array(2048);
    this.pitchProcessor = null;
    this.micCleanSetting = true;

    this.vadNoiseFloor = 0.0045;
    this.vadHoldUntilMs = 0;
    this.resampleCarry = 0;
    this.pcm12kFrame = new Int16Array(VOICE_RELAY_FRAME_SAMPLES);
    this.pcm12kOffset = 0;
    this.adpcmEncState = { predictor: 0, stepIndex: 0 };

    this.peerMixNodes = new Map(); // peerId -> { preFilterIn, gainNode, analyser, timeBuf, nextPlayTime, lastSeq }
    this.peerRtc = new Map(); // peerId -> { pc, makingOffer, ignoreOffer, isAudioConnected, dummyAudio, remoteSource, pendingCandidates }
    this.meterTimer = null;
  }

  ensureContext() {
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return null;
      this.ctx = new AudioCtx();
      this.masterOutGain = this.ctx.createGain();
      this.masterOutGain.gain.value = groupVoice.isDeafened ? 0 : 1.0;

      // If browser supports setSinkId on HTMLAudioElement, route master mix through sinkAudioEl when custom sink selected
      this.masterOutGain.connect(this.ctx.destination);

      this.rtcOutDest = this.ctx.createMediaStreamDestination();
      this.voiceIsolator = new WebHumanVoiceIsolator(this.ctx.sampleRate);
      this.pitchProcessor = new GranularPitchDisguiseProcessor(this.ctx.sampleRate);
    }
    if (this.ctx.state === "suspended") {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  async applyOutputSink(sinkId) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    if (typeof ctx.setSinkId === "function") {
      try {
        await ctx.setSinkId(sinkId || "");
        groupVoice.selectedSinkId = sinkId || "";
      } catch {}
    }
  }

  setDeafened(deafened) {
    if (this.ctx && this.masterOutGain) {
      this.masterOutGain.gain.setTargetAtTime(deafened ? 0 : 1.0, this.ctx.currentTime, 0.05);
    }
  }

  ensurePeerMix(peerId) {
    const ctx = this.ensureContext();
    if (!ctx) return null;
    let entry = this.peerMixNodes.get(peerId);
    if (!entry) {
      // Receiver vocal band-pass & ADPCM de-hiss filter (105 Hz .. 4200 Hz)
      const rxHpf = ctx.createBiquadFilter();
      rxHpf.type = "highpass";
      rxHpf.frequency.value = 105;
      rxHpf.Q.value = 0.707;

      const rxLpf = ctx.createBiquadFilter();
      rxLpf.type = "lowpass";
      rxLpf.frequency.value = 4200;
      rxLpf.Q.value = 0.707;

      const gainNode = ctx.createGain();
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      rxHpf.connect(rxLpf);
      rxLpf.connect(gainNode);
      gainNode.connect(analyser);
      analyser.connect(this.masterOutGain);
      entry = {
        inputNode: rxHpf,
        gainNode,
        analyser,
        timeBuf: new Float32Array(256),
        nextPlayTime: 0,
        lastSeq: -1,
      };
      this.peerMixNodes.set(peerId, entry);
      this.refreshPeerGain(peerId);
    }
    return entry;
  }

  refreshPeerGain(peerId) {
    const entry = this.peerMixNodes.get(peerId);
    if (!entry || !this.ctx) return;
    const blockedOrChatMuted =
      Boolean(activeRoom?.mutedPeerIds?.has(peerId)) ||
      Boolean(activeRoom?.bannedIds?.has(peerId)) ||
      prefs.blockedIds.includes(peerId);
    const voiceMuted = groupVoice.locallyMutedPeers.has(peerId);
    const vol = groupVoice.localPeerVolumes.has(peerId)
      ? groupVoice.localPeerVolumes.get(peerId)
      : 1.0;
    const effective = blockedOrChatMuted || voiceMuted || groupVoice.isDeafened ? 0 : vol;
    entry.gainNode.gain.setTargetAtTime(effective, this.ctx.currentTime, 0.04);
  }

  refreshAllPeerGains() {
    for (const peerId of this.peerMixNodes.keys()) {
      this.refreshPeerGain(peerId);
    }
  }

  async ensureMicCapture(cleanAudio = true) {
    const ctx = this.ensureContext();
    if (!ctx) throw new Error("Web Audio unavailable");
    if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
      throw new Error("Microphone access requires HTTPS or localhost");
    }

    if (this.micStream && this.micCleanSetting !== cleanAudio) {
      this.releaseMicCapture();
    }
    if (this.micStream && this.dspNode) {
      return true;
    }

    // Disable raw OS autoGainControl when spectral Voice Isolation is active so OS HAL never pumps up
    // background room/fan noise during pauses; WebHumanVoiceIsolator applies speech-only vocal leveling.
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: {
        echoCancellation: true,
        noiseSuppression: Boolean(cleanAudio),
        autoGainControl: !cleanAudio,
        channelCount: 1,
      },
      video: false,
    });

    this.micCleanSetting = Boolean(cleanAudio);
    this.micStream = stream;
    this.micSource = ctx.createMediaStreamSource(stream);
    this.highpassNode = ctx.createBiquadFilter();
    this.highpassNode.type = "highpass";
    this.highpassNode.frequency.value = cleanAudio ? 115 : 65;
    this.highpassNode.Q.value = 0.7071;

    // Anti-aliasing & high-frequency hiss elimination filter (4300 Hz)
    this.lowpassNode = ctx.createBiquadFilter();
    this.lowpassNode.type = "lowpass";
    this.lowpassNode.frequency.value = cleanAudio ? 4300 : 7500;
    this.lowpassNode.Q.value = 0.7071;

    this.dspNode = ctx.createScriptProcessor(2048, 1, 1);
    this.silentTapGain = ctx.createGain();
    this.silentTapGain.gain.value = 0;

    this.voiceIsolator?.reset();
    this.pitchProcessor?.reset();
    this.pcm12kOffset = 0;
    this.resampleCarry = 0;
    this.adpcmEncState = { predictor: 0, stepIndex: 0 };

    this.dspNode.onaudioprocess = (ev) => this.handleMicAudioBlock(ev);

    this.micSource.connect(this.highpassNode);
    this.highpassNode.connect(this.lowpassNode);
    this.lowpassNode.connect(this.dspNode);
    this.dspNode.connect(this.rtcOutDest);
    // Keep ScriptProcessor clocked consistently across Safari & Chrome without audible self-loopback
    this.dspNode.connect(this.silentTapGain);
    this.silentTapGain.connect(ctx.destination);

    this.attachOutgoingTrackToAllPeers();
    return true;
  }

  releaseMicCapture() {
    if (this.dspNode) {
      try {
        this.dspNode.onaudioprocess = null;
        this.dspNode.disconnect();
      } catch {}
      this.dspNode = null;
    }
    if (this.lowpassNode) {
      try {
        this.lowpassNode.disconnect();
      } catch {}
      this.lowpassNode = null;
    }
    if (this.highpassNode) {
      try {
        this.highpassNode.disconnect();
      } catch {}
      this.highpassNode = null;
    }
    if (this.micSource) {
      try {
        this.micSource.disconnect();
      } catch {}
      this.micSource = null;
    }
    if (this.silentTapGain) {
      try {
        this.silentTapGain.disconnect();
      } catch {}
      this.silentTapGain = null;
    }
    if (this.micStream) {
      for (const tr of this.micStream.getTracks()) {
        try {
          tr.stop();
        } catch {}
      }
      this.micStream = null;
    }
    groupVoice.myAudioLevel = 0;
    groupVoice.mySpeakingUntilMs = 0;
  }

  handleMicAudioBlock(ev) {
    const input = ev.inputBuffer.getChannelData(0);
    const output = ev.outputBuffer.getChannelData(0);
    const len = input.length;
    const now = Date.now();
    const isPtt = groupVoice.myMicMode === "PUSH_TO_TALK";

    const canSpeak =
      groupVoice.inVoice &&
      groupVoice.myRole === "SPEAKER" &&
      !groupVoice.mutedByHost &&
      (groupVoice.myMicMode === "OPEN_MIC" ||
        (isPtt && (groupVoice.isPttPressed || now < groupVoice.pttReleaseHoldUntilMs)));

    if (!canSpeak) {
      // Passively track ambient fan/room noise spectrum while PTT button is idle
      if (groupVoice.cleanAudioEnabled && isPtt && this.voiceIsolator) {
        this.voiceIsolator.calibratePassive(input);
      }
      output.fill(0);
      groupVoice.myAudioLevel *= 0.65;
      return;
    }

    let cleanSource = input;
    let voiceDetected = false;
    let cleanRms = 0;

    if (groupVoice.cleanAudioEnabled && this.voiceIsolator) {
      if (this.isolatedScratch.length !== len) {
        this.isolatedScratch = new Float32Array(len);
      }
      const iso = this.voiceIsolator.processBlock(input, this.isolatedScratch, isPtt);
      cleanSource = this.isolatedScratch;
      voiceDetected = iso.isHumanSpeech;
      cleanRms = iso.cleanRms;
      if (!voiceDetected && !(isPtt && cleanRms >= 0.0025)) {
        output.fill(0);
        groupVoice.myAudioLevel *= 0.7;
        return;
      }
    } else {
      let sumSq = 0;
      for (let i = 0; i < len; i++) {
        const s = input[i];
        sumSq += s * s;
      }
      cleanRms = Math.sqrt(sumSq / len);
      if (cleanRms < this.vadNoiseFloor * 1.6) {
        this.vadNoiseFloor = this.vadNoiseFloor * 0.96 + Math.max(0.0022, cleanRms) * 0.04;
      }
      const threshold = Math.max(0.0085, Math.min(0.032, this.vadNoiseFloor * 2.55));
      if (isPtt || cleanRms >= threshold) {
        this.vadHoldUntilMs = now + (isPtt ? 120 : 280);
      }
      voiceDetected = isPtt || now < this.vadHoldUntilMs;
      if (!voiceDetected) {
        output.fill(0);
        groupVoice.myAudioLevel *= 0.7;
        return;
      }
    }

    const ratio = VOICE_PITCH_RATIOS[groupVoice.myPitchPreset] || 1.0;
    this.pitchProcessor.processBlock(cleanSource, output, ratio);

    const visualLevel = voiceDetected ? Math.min(1, cleanRms * 10.5) : 0;
    groupVoice.myAudioLevel = groupVoice.myAudioLevel * 0.35 + visualLevel * 0.65;
    if (voiceDetected) {
      groupVoice.mySpeakingUntilMs = now + 260;
      noteVoiceSpeechForDucking();
    }

    // Downsample spectrally isolated & pitch-disguised output to 12 kHz IMA-ADPCM ONLY if at least one peer lacks P2P WebRTC
    if (this.shouldTransmitRelayFallback()) {
      const inRate = this.ctx ? this.ctx.sampleRate : 48000;
      const step = inRate / VOICE_RELAY_SAMPLE_RATE;
      let idx = this.resampleCarry;
      while (idx < len) {
        const i0 = Math.floor(idx);
        const i1 = Math.min(len - 1, i0 + 1);
        const frac = idx - i0;
        const sampleF = output[i0] * (1 - frac) + output[i1] * frac;
        const clamped = Math.max(-1, Math.min(1, sampleF));
        this.pcm12kFrame[this.pcm12kOffset++] = Math.round(clamped * 32767);
        if (this.pcm12kOffset >= VOICE_RELAY_FRAME_SAMPLES) {
          this.pcm12kOffset = 0;
          const adpcmBytes = encodeImaAdpcmFrame(this.pcm12kFrame, this.adpcmEncState);
          publishEncryptedVoiceRelayFrame(adpcmBytes);
        }
        idx += step;
      }
      this.resampleCarry = idx - len;
    } else {
      this.pcm12kOffset = 0;
    }
  }

  shouldTransmitRelayFallback() {
    if (!activeRoom?.isGroup || !groupVoice.inVoice) return false;
    let hasOtherVoiceParticipants = false;
    for (const [peerId] of groupVoice.participants.entries()) {
      if (peerId === prefs.anonId) continue;
      hasOtherVoiceParticipants = true;
      const rtcEntry = this.peerRtc.get(peerId);
      if (!rtcEntry || !rtcEntry.isAudioConnected) {
        return true;
      }
    }
    // Even if a listener just joined and their first VOICE_STATE is in-flight, transmit if room has >1 member and no RTC peer covers everyone
    if (!hasOtherVoiceParticipants && (activeRoom.members?.size || 1) > 1) {
      return true;
    }
    return false;
  }

  pushIncomingRelayFrame(senderId, seq, adpcmBytes) {
    if (!groupVoice.inVoice || !activeRoom?.isGroup || senderId === prefs.anonId) return;
    if (
      activeRoom.bannedIds.has(senderId) ||
      activeRoom.mutedPeerIds.has(senderId) ||
      prefs.blockedIds.includes(senderId)
    ) {
      return;
    }
    // Deduplicate: if direct P2P WebRTC stream from senderId is actively connected, ignore relay fallback frame!
    const rtc = this.peerRtc.get(senderId);
    if (rtc && rtc.isAudioConnected) {
      return;
    }

    const decoded = decodeImaAdpcmFrame(adpcmBytes);
    if (!decoded) return;

    const mix = this.ensurePeerMix(senderId);
    if (!mix || !this.ctx) return;

    const nowTime = this.ctx.currentTime;
    // Adaptive jitter buffer: 85ms initial cushion; catch up if drift exceeds 320ms
    const isDiscontinuous = mix.nextPlayTime < nowTime + 0.01 || mix.nextPlayTime > nowTime + 0.34;
    if (isDiscontinuous) {
      mix.nextPlayTime = nowTime + 0.085;
      // Soft 16-sample onset ramp to prevent click
      for (let i = 0; i < 16; i++) {
        decoded.samples[i] *= i / 16;
      }
    }

    if (!groupVoice.isDeafened && !groupVoice.locallyMutedPeers.has(senderId)) {
      const audioBuf = this.ctx.createBuffer(1, VOICE_RELAY_FRAME_SAMPLES, VOICE_RELAY_SAMPLE_RATE);
      audioBuf.copyToChannel(decoded.samples, 0);
      const src = this.ctx.createBufferSource();
      src.buffer = audioBuf;
      src.connect(mix.inputNode || mix.gainNode);
      src.start(mix.nextPlayTime);
    }
    mix.nextPlayTime += VOICE_RELAY_FRAME_SAMPLES / VOICE_RELAY_SAMPLE_RATE;
    mix.lastSeq = seq;

    const nowMs = Date.now();
    let p = groupVoice.participants.get(senderId);
    if (!p) {
      p = {
        anonId: senderId,
        alias: resolveGroupSenderAlias(senderId),
        colorIndex: colorIndexForAnonId(senderId),
        role: "SPEAKER",
        micMode: "OPEN_MIC",
        pitchPreset: "NATURAL",
        speaking: true,
        audioLevel: 0,
        speakingUntilMs: 0,
        mutedByHost: false,
        transport: "ENCRYPTED_RELAY",
        updatedAtMs: nowMs,
      };
      groupVoice.participants.set(senderId, p);
    } else if (p.transport !== "P2P_RTC") {
      p.transport = "ENCRYPTED_RELAY";
    }
    p.updatedAtMs = nowMs;
    const lvl = Math.min(1, decoded.rms * 9.5);
    p.audioLevel = p.audioLevel * 0.3 + lvl * 0.7;
    if (decoded.rms > 0.005) {
      p.speakingUntilMs = nowMs + 260;
      p.speaking = true;
      if (!groupVoice.locallyMutedPeers.has(senderId)) {
        noteVoiceSpeechForDucking();
      }
    }
  }

  attachOutgoingTrackToAllPeers() {
    if (!this.rtcOutDest) return;
    const outStream = this.rtcOutDest.stream;
    const outTrack = outStream.getAudioTracks()[0];
    if (!outTrack) return;
    for (const entry of this.peerRtc.values()) {
      const senders = entry.pc.getSenders();
      const audioSender = senders.find((s) => s.track && s.track.kind === "audio");
      if (audioSender) {
        audioSender.replaceTrack(outTrack).catch(() => {});
      } else {
        try {
          entry.pc.addTrack(outTrack, outStream);
        } catch {}
      }
    }
  }

  syncRtcMesh() {
    if (!groupVoice.inVoice || !activeRoom?.isGroup || typeof RTCPeerConnection === "undefined") {
      this.closeAllRtcPeers();
      return;
    }
    this.ensureContext();

    const activeVoicePeerIds = new Set();
    for (const [peerId] of groupVoice.participants.entries()) {
      if (peerId === prefs.anonId) continue;
      if (activeRoom.bannedIds.has(peerId) || prefs.blockedIds.includes(peerId)) continue;
      activeVoicePeerIds.add(peerId);
      if (!this.peerRtc.has(peerId)) {
        this.createRtcPeer(peerId);
      }
    }

    for (const peerId of Array.from(this.peerRtc.keys())) {
      if (!activeVoicePeerIds.has(peerId)) {
        this.closeRtcPeer(peerId);
      }
    }
  }

  createRtcPeer(peerId) {
    if (typeof RTCPeerConnection === "undefined" || !activeRoom?.isGroup) return null;
    const ctx = this.ensureContext();
    if (!ctx) return null;

    const pc = new RTCPeerConnection(RTC_ICE_CONFIG);
    const entry = {
      pc,
      makingOffer: false,
      ignoreOffer: false,
      isAudioConnected: false,
      dummyAudio: null,
      remoteSource: null,
      pendingCandidates: [],
    };
    this.peerRtc.set(peerId, entry);

    if (this.rtcOutDest) {
      const outStream = this.rtcOutDest.stream;
      const outTrack = outStream.getAudioTracks()[0];
      if (outTrack) {
        try {
          pc.addTrack(outTrack, outStream);
        } catch {}
      }
    }

    const roomIdSnapshot = activeRoom.id;
    const polite = prefs.anonId < peerId;

    pc.onnegotiationneeded = async () => {
      if (!activeRoom || activeRoom.id !== roomIdSnapshot || !groupVoice.inVoice) return;
      // Deterministic initiator avoids simultaneous initial offer storms while still supporting renegotiation
      try {
        entry.makingOffer = true;
        await pc.setLocalDescription();
        await sendEncryptedVoiceRtcSignal(peerId, {
          sdp: pc.localDescription,
        });
      } catch {
      } finally {
        entry.makingOffer = false;
      }
    };

    pc.onicecandidate = ({ candidate }) => {
      if (!candidate || !activeRoom || activeRoom.id !== roomIdSnapshot) return;
      sendEncryptedVoiceRtcSignal(peerId, { candidate });
    };

    pc.ontrack = (ev) => {
      const remoteStream = ev.streams?.[0] || new MediaStream([ev.track]);
      // Chrome requires an HTMLAudioElement sink attached to remote WebRTC MediaStream to pump WebAudio nodes reliably
      if (!entry.dummyAudio) {
        const a = new Audio();
        a.muted = true;
        a.playsInline = true;
        a.srcObject = remoteStream;
        a.play().catch(() => {});
        entry.dummyAudio = a;
      } else {
        entry.dummyAudio.srcObject = remoteStream;
      }
      if (entry.remoteSource) {
        try {
          entry.remoteSource.disconnect();
        } catch {}
      }
      const mix = this.ensurePeerMix(peerId);
      if (mix && this.ctx) {
        entry.remoteSource = this.ctx.createMediaStreamSource(remoteStream);
        entry.remoteSource.connect(mix.inputNode || mix.gainNode);
      }
      this.updateRtcConnectionFlag(peerId, entry);
    };

    pc.onconnectionstatechange = () => {
      this.updateRtcConnectionFlag(peerId, entry);
    };
    pc.oniceconnectionstatechange = () => {
      this.updateRtcConnectionFlag(peerId, entry);
    };

    // Impolite peer kicks off initial transceiver/offer if no track added yet
    if (!polite && pc.getSenders().length === 0) {
      try {
        pc.addTransceiver("audio", { direction: "sendrecv" });
      } catch {}
    }

    return entry;
  }

  updateRtcConnectionFlag(peerId, entry) {
    const ice = entry.pc.iceConnectionState;
    const conn = entry.pc.connectionState;
    const connected =
      Boolean(entry.remoteSource) &&
      (conn === "connected" || ice === "connected" || ice === "completed");
    entry.isAudioConnected = connected;
    const p = groupVoice.participants.get(peerId);
    if (p) {
      p.transport = connected ? "P2P_RTC" : "ENCRYPTED_RELAY";
    }
  }

  async handleIncomingRtcSignal(fromId, signal) {
    if (!groupVoice.inVoice || !activeRoom?.isGroup || typeof RTCPeerConnection === "undefined") {
      return;
    }
    if (activeRoom.bannedIds.has(fromId) || prefs.blockedIds.includes(fromId)) return;

    let entry = this.peerRtc.get(fromId);
    if (!entry) {
      entry = this.createRtcPeer(fromId);
    }
    if (!entry) return;

    const pc = entry.pc;
    const polite = prefs.anonId < fromId;

    try {
      if (signal.sdp) {
        const offerCollision =
          signal.sdp.type === "offer" && (entry.makingOffer || pc.signalingState !== "stable");
        entry.ignoreOffer = !polite && offerCollision;
        if (entry.ignoreOffer) return;

        await pc.setRemoteDescription(signal.sdp);
        while (entry.pendingCandidates.length > 0) {
          const cand = entry.pendingCandidates.shift();
          try {
            await pc.addIceCandidate(cand);
          } catch {}
        }
        if (signal.sdp.type === "offer") {
          await pc.setLocalDescription();
          await sendEncryptedVoiceRtcSignal(fromId, {
            sdp: pc.localDescription,
          });
        }
      } else if (signal.candidate) {
        if (entry.ignoreOffer) return;
        if (pc.remoteDescription && pc.remoteDescription.type) {
          await pc.addIceCandidate(signal.candidate);
        } else {
          entry.pendingCandidates.push(signal.candidate);
        }
      }
    } catch {}
  }

  closeRtcPeer(peerId) {
    const entry = this.peerRtc.get(peerId);
    if (!entry) return;
    this.peerRtc.delete(peerId);
    if (entry.remoteSource) {
      try {
        entry.remoteSource.disconnect();
      } catch {}
    }
    if (entry.dummyAudio) {
      try {
        entry.dummyAudio.pause();
        entry.dummyAudio.srcObject = null;
      } catch {}
    }
    try {
      entry.pc.onnegotiationneeded = null;
      entry.pc.onicecandidate = null;
      entry.pc.ontrack = null;
      entry.pc.close();
    } catch {}
  }

  closeAllRtcPeers() {
    for (const peerId of Array.from(this.peerRtc.keys())) {
      this.closeRtcPeer(peerId);
    }
  }

  removePeer(peerId) {
    this.closeRtcPeer(peerId);
    const mix = this.peerMixNodes.get(peerId);
    if (mix) {
      this.peerMixNodes.delete(peerId);
      try {
        mix.gainNode.disconnect();
        mix.analyser.disconnect();
      } catch {}
    }
  }

  startMeterLoop() {
    if (this.meterTimer) return;
    this.meterTimer = setInterval(() => this.tickVoiceMeters(), 75);
  }

  stopMeterLoop() {
    clearInterval(this.meterTimer);
    this.meterTimer = null;
  }

  tickVoiceMeters() {
    if (!activeRoom?.isGroup) return;
    const now = Date.now();

    // Update remote P2P WebRTC analyser levels & decay speaking flags
    for (const [peerId, p] of groupVoice.participants.entries()) {
      if (peerId === prefs.anonId) continue;
      const rtc = this.peerRtc.get(peerId);
      const mix = this.peerMixNodes.get(peerId);
      if (rtc && rtc.isAudioConnected && mix && p.role === "SPEAKER" && p.micMode !== "MUTED") {
        mix.analyser.getFloatTimeDomainData(mix.timeBuf);
        let sq = 0;
        for (let i = 0; i < mix.timeBuf.length; i++) {
          sq += mix.timeBuf[i] * mix.timeBuf[i];
        }
        const rms = Math.sqrt(sq / mix.timeBuf.length);
        const lvl = Math.min(1, rms * 10.5);
        p.audioLevel = p.audioLevel * 0.35 + lvl * 0.65;
        if (rms > 0.008) {
          p.speakingUntilMs = now + 260;
          if (!groupVoice.locallyMutedPeers.has(peerId)) {
            noteVoiceSpeechForDucking();
          }
        }
      } else if (now > (p.speakingUntilMs || 0)) {
        p.audioLevel *= 0.68;
      }
      p.speaking = now < (p.speakingUntilMs || 0) && p.role === "SPEAKER" && p.micMode !== "MUTED";
    }

    // Update my own participant entry
    if (groupVoice.inVoice) {
      const meSpeaking =
        groupVoice.myRole === "SPEAKER" &&
        !groupVoice.mutedByHost &&
        now < groupVoice.mySpeakingUntilMs;
      if (!meSpeaking) {
        groupVoice.myAudioLevel *= 0.68;
      }
      const meEntry = groupVoice.participants.get(prefs.anonId);
      if (meEntry) {
        meEntry.role = groupVoice.myRole;
        meEntry.micMode = groupVoice.myMicMode;
        meEntry.pitchPreset = groupVoice.myPitchPreset;
        meEntry.mutedByHost = groupVoice.mutedByHost;
        meEntry.speaking = meSpeaking;
        meEntry.audioLevel = groupVoice.myAudioLevel;
        meEntry.speakingUntilMs = groupVoice.mySpeakingUntilMs;
        meEntry.updatedAtMs = now;
      }
      if (meSpeaking !== groupVoice.lastSpeakingBroadcast) {
        groupVoice.lastSpeakingBroadcast = meSpeaking;
        broadcastMyVoiceState();
      }
    }

    // Evaluate smooth 650ms hold music & ambient auto-ducking
    const shouldDuck =
      groupVoice.inVoice &&
      !groupVoice.isDeafened &&
      now < groupVoice.lastVoiceDuckUntilMs;
    if (shouldDuck !== groupVoice.isDuckingApplied) {
      groupVoice.isDuckingApplied = shouldDuck;
      musicController.setDucked(shouldDuck);
      refreshAmbientDucking();
    }

    updateLiveVoiceSpeakingDom();
  }

  teardownAll() {
    this.stopMeterLoop();
    this.releaseMicCapture();
    this.closeAllRtcPeers();
    for (const peerId of Array.from(this.peerMixNodes.keys())) {
      this.removePeer(peerId);
    }
  }
}

const groupVoiceEngine = new WebGroupVoiceEngine();

function groupVoiceTopic(roomId) {
  return `${TOPIC_PREFIX}/gvoice/${roomId}`;
}

function noteVoiceSpeechForDucking() {
  if (!groupVoice.inVoice || groupVoice.isDeafened) return;
  groupVoice.lastVoiceDuckUntilMs = Date.now() + VOICE_DUCK_HOLD_MS;
  if (!groupVoice.isDuckingApplied) {
    groupVoice.isDuckingApplied = true;
    musicController.setDucked(true);
    refreshAmbientDucking();
  }
}

function resetGroupVoiceState(unsubscribeTopic = true) {
  if (unsubscribeTopic && groupVoice.subscribedVoiceTopic) {
    mqtt?.unsubscribe(groupVoice.subscribedVoiceTopic);
  }
  groupVoiceEngine.teardownAll();
  musicController.setDucked(false);
  groupVoice = {
    inVoice: false,
    myRole: "LISTENER",
    myMicMode: "MUTED",
    isPttPressed: false,
    pttReleaseHoldUntilMs: 0,
    myPitchPreset: groupVoice.myPitchPreset || "NATURAL",
    cleanAudioEnabled: groupVoice.cleanAudioEnabled !== false,
    isDeafened: false,
    selectedSinkId: groupVoice.selectedSinkId || "",
    mutedByHost: false,
    myAudioLevel: 0,
    mySpeakingUntilMs: 0,
    lastSpeakingBroadcast: false,
    lastVoiceDuckUntilMs: 0,
    isDuckingApplied: false,
    relaySeq: 0,
    subscribedVoiceTopic: null,
    participants: new Map(),
    localPeerVolumes: new Map(),
    locallyMutedPeers: new Set(),
  };
  renderCircleVoiceBar();
}

function activeVoiceSpeakerCount(excludeAnonId = null) {
  let count = 0;
  for (const [id, p] of groupVoice.participants.entries()) {
    if (excludeAnonId && id === excludeAnonId) continue;
    if (p.role === "SPEAKER") count += 1;
  }
  return count;
}

function serializeMyVoiceSummary() {
  if (!groupVoice.inVoice) return { inVoice: false };
  return {
    inVoice: true,
    role: groupVoice.myRole,
    micMode: groupVoice.myMicMode,
    pitchPreset: groupVoice.myPitchPreset,
    speaking: Boolean(
      groupVoice.myRole === "SPEAKER" &&
        !groupVoice.mutedByHost &&
        Date.now() < groupVoice.mySpeakingUntilMs
    ),
    mutedByHost: Boolean(groupVoice.mutedByHost),
  };
}

function serializeRoomVoiceStatesForAccept() {
  const arr = [];
  for (const p of groupVoice.participants.values()) {
    arr.push({
      anonId: p.anonId,
      alias: p.alias,
      colorIndex: p.colorIndex,
      role: p.role,
      micMode: p.micMode,
      pitchPreset: p.pitchPreset,
      mutedByHost: Boolean(p.mutedByHost),
    });
  }
  return arr;
}

async function broadcastMyVoiceState() {
  if (!activeRoom?.isGroup) return;
  await publishRoomEncrypted({
    type: "VOICE_STATE",
    senderId: prefs.anonId,
    alias: myGroupAlias(),
    colorIndex: myGroupColorIndex(),
    inVoice: groupVoice.inVoice,
    role: groupVoice.myRole,
    micMode: groupVoice.myMicMode,
    pitchPreset: groupVoice.myPitchPreset,
    speaking: Boolean(
      groupVoice.inVoice &&
        groupVoice.myRole === "SPEAKER" &&
        !groupVoice.mutedByHost &&
        Date.now() < groupVoice.mySpeakingUntilMs
    ),
    mutedByHost: Boolean(groupVoice.mutedByHost),
    ts: Date.now(),
  });
  if (activeRoom.hostId === prefs.anonId && activeRoom.isPublic) {
    broadcastPublicGroupBeacon();
  }
}

async function sendEncryptedVoiceRtcSignal(targetPeerId, signalObj) {
  if (!activeRoom?.isGroup || !targetPeerId) return;
  const envelope = await encryptRoomPacket(activeRoom.roomKey, {
    roomId: activeRoom.id,
    fromId: prefs.anonId,
    signal: signalObj,
    ts: Date.now(),
  });
  mqtt?.publish(
    `${TOPIC_PREFIX}/inbox/${targetPeerId}`,
    JSON.stringify({
      type: "VOICE_RTC_SIGNAL",
      roomId: activeRoom.id,
      fromId: prefs.anonId,
      envelope,
    })
  );
}

async function publishEncryptedVoiceRelayFrame(adpcmBytes) {
  if (!activeRoom?.isGroup || !groupVoice.inVoice) return;
  const b64 = bytesToBase64(adpcmBytes);
  const seq = (groupVoice.relaySeq = (groupVoice.relaySeq + 1) & 0x7fffffff);
  const envelope = await encryptRoomPacket(activeRoom.roomKey, {
    t: "VF",
    u: prefs.anonId,
    q: seq,
    r: VOICE_RELAY_SAMPLE_RATE,
    p: groupVoice.myPitchPreset !== "NATURAL" ? 1 : 0,
    d: b64,
  });
  mqtt?.publish(groupVoiceTopic(activeRoom.id), envelope);
}

async function handleIncomingGroupVoiceTopicPacket(payloadStr) {
  if (!activeRoom?.isGroup || !groupVoice.inVoice) return;
  const pkt = await decryptRoomPacket(activeRoom.roomKey, payloadStr);
  if (!pkt || pkt.t !== "VF" || !pkt.u || !pkt.d || pkt.u === prefs.anonId) return;
  try {
    const rawBytes = base64ToBytes(String(pkt.d));
    groupVoiceEngine.pushIncomingRelayFrame(String(pkt.u), Number(pkt.q || 0), rawBytes);
  } catch {}
}

function applyRemoteVoiceParticipantState(senderId, vData) {
  if (!activeRoom?.isGroup || !senderId || senderId === prefs.anonId) return;
  if (!vData || vData.inVoice === false) {
    if (groupVoice.participants.delete(senderId)) {
      groupVoiceEngine.removePeer(senderId);
      renderCircleVoiceBar();
      renderGroupVoiceModalIfOpen();
    }
    return;
  }

  const now = Date.now();
  const prev = groupVoice.participants.get(senderId);
  const alias = sanitizeNickname(vData.alias) || resolveGroupSenderAlias(senderId);
  const role = vData.role === "SPEAKER" ? "SPEAKER" : "LISTENER";
  const micMode = ["MUTED", "OPEN_MIC", "PUSH_TO_TALK"].includes(vData.micMode)
    ? vData.micMode
    : role === "SPEAKER"
    ? "OPEN_MIC"
    : "MUTED";
  const pitchPreset = ["NATURAL", "VELVET_LOW", "MIST_HIGH"].includes(vData.pitchPreset)
    ? vData.pitchPreset
    : "NATURAL";

  const entry = {
    anonId: senderId,
    alias,
    colorIndex: Number.isFinite(vData.colorIndex) ? Number(vData.colorIndex) : colorIndexForAnonId(senderId),
    role,
    micMode,
    pitchPreset,
    speaking: Boolean(vData.speaking && role === "SPEAKER" && micMode !== "MUTED"),
    audioLevel: prev ? prev.audioLevel : vData.speaking ? 0.45 : 0,
    speakingUntilMs: vData.speaking ? Math.max(prev?.speakingUntilMs || 0, now + 450) : (prev?.speakingUntilMs || 0),
    mutedByHost: Boolean(vData.mutedByHost),
    transport: prev?.transport || "ENCRYPTED_RELAY",
    updatedAtMs: now,
  };
  groupVoice.participants.set(senderId, entry);
  if (entry.speaking && groupVoice.inVoice && !groupVoice.locallyMutedPeers.has(senderId)) {
    noteVoiceSpeechForDucking();
  }
  if (groupVoice.inVoice) {
    groupVoiceEngine.syncRtcMesh();
  }
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
}

async function joinGroupVoiceLounge() {
  if (!activeRoom?.isGroup) return;
  if (groupVoice.inVoice) {
    openGroupVoiceModal();
    return;
  }
  ambientAudio.unlock();
  notifSounds.unlock();
  groupVoiceEngine.ensureContext();
  if (groupVoice.selectedSinkId) {
    groupVoiceEngine.applyOutputSink(groupVoice.selectedSinkId);
  }

  const vTopic = groupVoiceTopic(activeRoom.id);
  mqtt?.subscribe(vTopic);
  groupVoice.subscribedVoiceTopic = vTopic;
  groupVoice.inVoice = true;
  groupVoice.myRole = "LISTENER";
  groupVoice.myMicMode = "MUTED";
  groupVoice.isPttPressed = false;
  groupVoice.mutedByHost = false;

  groupVoice.participants.set(prefs.anonId, {
    anonId: prefs.anonId,
    alias: myGroupAlias(),
    colorIndex: myGroupColorIndex(),
    role: "LISTENER",
    micMode: "MUTED",
    pitchPreset: groupVoice.myPitchPreset,
    speaking: false,
    audioLevel: 0,
    speakingUntilMs: 0,
    mutedByHost: false,
    transport: "LOCAL",
    updatedAtMs: Date.now(),
  });

  groupVoiceEngine.setDeafened(groupVoice.isDeafened);
  groupVoiceEngine.startMeterLoop();
  groupVoiceEngine.syncRtcMesh();
  await broadcastMyVoiceState();
  await refreshVoiceOutputSinkOptions();

  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  showToast("Joined voice lounge (muted) — tap Mic or hold PTT to talk");
}

async function leaveGroupVoiceLounge(silent = false) {
  if (!groupVoice.inVoice) return;
  if (groupVoice.subscribedVoiceTopic) {
    mqtt?.unsubscribe(groupVoice.subscribedVoiceTopic);
    groupVoice.subscribedVoiceTopic = null;
  }
  groupVoice.inVoice = false;
  groupVoice.myRole = "LISTENER";
  groupVoice.myMicMode = "MUTED";
  groupVoice.isPttPressed = false;
  groupVoice.pttReleaseHoldUntilMs = 0;
  groupVoice.myAudioLevel = 0;
  groupVoice.mySpeakingUntilMs = 0;
  groupVoice.participants.delete(prefs.anonId);
  groupVoiceEngine.teardownAll();
  musicController.setDucked(false);
  groupVoice.isDuckingApplied = false;
  refreshAmbientDucking();

  if (activeRoom?.isGroup) {
    await broadcastMyVoiceState();
  }
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  if (!silent) {
    showToast("Left voice lounge");
  }
}

async function setGroupVoiceMicMode(targetMode) {
  if (!activeRoom?.isGroup) return;
  if (!groupVoice.inVoice) {
    await joinGroupVoiceLounge();
  }

  if (targetMode === "MUTED") {
    groupVoice.myMicMode = "MUTED";
    groupVoice.myRole = "LISTENER";
    groupVoice.isPttPressed = false;
    groupVoice.pttReleaseHoldUntilMs = 0;
    groupVoiceEngine.releaseMicCapture();
    syncMyParticipantRecord();
    await broadcastMyVoiceState();
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
    return;
  }

  // Claiming a SPEAKER slot (max 6 simultaneous live speakers)
  const otherSpeakers = activeVoiceSpeakerCount(prefs.anonId);
  if (otherSpeakers >= MAX_GROUP_VOICE_SPEAKERS) {
    showToast("All 6 live speaker slots are currently active — listening in");
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
    return;
  }

  try {
    await groupVoiceEngine.ensureMicCapture(groupVoice.cleanAudioEnabled);
  } catch (err) {
    groupVoice.myMicMode = "MUTED";
    groupVoice.myRole = "LISTENER";
    syncMyParticipantRecord();
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
    showToast("Microphone permission blocked — staying in listen-only mode");
    return;
  }

  groupVoice.mutedByHost = false;
  groupVoice.myRole = "SPEAKER";
  groupVoice.myMicMode = targetMode === "PUSH_TO_TALK" ? "PUSH_TO_TALK" : "OPEN_MIC";
  groupVoice.isPttPressed = false;
  syncMyParticipantRecord();
  groupVoiceEngine.syncRtcMesh();
  await broadcastMyVoiceState();
  await refreshVoiceOutputSinkOptions();

  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  if (groupVoice.myMicMode === "OPEN_MIC") {
    showToast("Open Mic active");
  } else {
    showToast("Push-to-Talk ready — hold button or Space to speak");
  }
}

async function beginVoicePushToTalk() {
  if (!activeRoom?.isGroup) return;
  if (!groupVoice.inVoice) {
    await joinGroupVoiceLounge();
  }
  if (groupVoice.myRole !== "SPEAKER" || groupVoice.myMicMode === "MUTED") {
    const otherSpeakers = activeVoiceSpeakerCount(prefs.anonId);
    if (otherSpeakers >= MAX_GROUP_VOICE_SPEAKERS) {
      showToast("6/6 speaker slots full right now");
      return;
    }
    try {
      await groupVoiceEngine.ensureMicCapture(groupVoice.cleanAudioEnabled);
    } catch {
      showToast("Allow microphone access to use Push-to-Talk");
      return;
    }
    groupVoice.mutedByHost = false;
    groupVoice.myRole = "SPEAKER";
    groupVoice.myMicMode = "PUSH_TO_TALK";
    syncMyParticipantRecord();
    groupVoiceEngine.syncRtcMesh();
  } else if (groupVoice.myMicMode === "OPEN_MIC") {
    // Pressing Hold switches smoothly to PTT latch while held
    groupVoice.myMicMode = "PUSH_TO_TALK";
    syncMyParticipantRecord();
  }

  if (!groupVoice.isPttPressed) {
    groupVoice.isPttPressed = true;
    groupVoice.pttReleaseHoldUntilMs = 0;
    notifSounds.playPttChirp(true);
    broadcastMyVoiceState();
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
  }
}

function endVoicePushToTalk() {
  if (!groupVoice.isPttPressed) return;
  groupVoice.isPttPressed = false;
  // 120ms tail hold prevents clipping final syllable
  groupVoice.pttReleaseHoldUntilMs = Date.now() + 120;
  notifSounds.playPttChirp(false);
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
}

function setGroupVoicePitchPreset(preset) {
  if (!["NATURAL", "VELVET_LOW", "MIST_HIGH"].includes(preset)) return;
  groupVoice.myPitchPreset = preset;
  syncMyParticipantRecord();
  if (groupVoice.inVoice) {
    broadcastMyVoiceState();
  }
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  const labels = {
    NATURAL: "Voice disguise off (Natural)",
    VELVET_LOW: "Voice disguise: Velvet Low",
    MIST_HIGH: "Voice disguise: Mist High",
  };
  showToast(labels[preset]);
}

async function toggleGroupVoiceCleanAudio() {
  groupVoice.cleanAudioEnabled = !groupVoice.cleanAudioEnabled;
  if (groupVoice.inVoice && groupVoice.myRole === "SPEAKER" && groupVoiceEngine.micStream) {
    try {
      await groupVoiceEngine.ensureMicCapture(groupVoice.cleanAudioEnabled);
    } catch {}
  }
  renderGroupVoiceModalIfOpen();
  showToast(
    groupVoice.cleanAudioEnabled
      ? "Voice isolation & spectral noise shield ON"
      : "Voice isolation OFF (raw studio capture)"
  );
}

function toggleGroupVoiceDeafen() {
  groupVoice.isDeafened = !groupVoice.isDeafened;
  groupVoiceEngine.setDeafened(groupVoice.isDeafened);
  groupVoiceEngine.refreshAllPeerGains();
  if (groupVoice.isDeafened) {
    musicController.setDucked(false);
    groupVoice.isDuckingApplied = false;
    refreshAmbientDucking();
  }
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  showToast(groupVoice.isDeafened ? "Voice output muted (Deafened)" : "Voice speaker output active");
}

function toggleLocalVoiceMuteForPeer(peerId) {
  if (!peerId || peerId === prefs.anonId) return;
  const alias = resolveGroupSenderAlias(peerId);
  if (groupVoice.locallyMutedPeers.has(peerId)) {
    groupVoice.locallyMutedPeers.delete(peerId);
    showToast(`Unmuted ${alias}'s voice`);
  } else {
    groupVoice.locallyMutedPeers.add(peerId);
    showToast(`Muted ${alias}'s voice on your device`);
  }
  groupVoiceEngine.refreshPeerGain(peerId);
  renderGroupVoiceModalIfOpen();
}

function setLocalVoiceVolumeForPeer(peerId, pctVal) {
  if (!peerId || peerId === prefs.anonId) return;
  const clamped = Math.max(0, Math.min(1.5, Number(pctVal || 100) / 100));
  groupVoice.localPeerVolumes.set(peerId, clamped);
  if (clamped > 0 && groupVoice.locallyMutedPeers.has(peerId)) {
    groupVoice.locallyMutedPeers.delete(peerId);
  }
  groupVoiceEngine.refreshPeerGain(peerId);
}

async function hostModerateVoiceSpeaker(targetId, action) {
  if (!activeRoom?.isGroup || activeRoom.hostId !== prefs.anonId) return;
  if (!targetId || targetId === prefs.anonId) return;
  const targetAlias = resolveGroupSenderAlias(targetId);
  await publishRoomEncrypted({
    type: "VOICE_MOD",
    senderId: prefs.anonId,
    senderAlias: myGroupAlias(),
    targetId,
    targetAlias,
    action, // "MUTE_MIC" | "DEMOTE_LISTENER"
    ts: Date.now(),
  });
  const p = groupVoice.participants.get(targetId);
  if (p) {
    if (action === "DEMOTE_LISTENER") {
      p.role = "LISTENER";
      p.micMode = "MUTED";
      p.speaking = false;
    } else {
      p.micMode = "MUTED";
      p.mutedByHost = true;
      p.speaking = false;
    }
  }
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  showToast(
    action === "DEMOTE_LISTENER"
      ? `Moved ${targetAlias} to listener`
      : `Muted ${targetAlias}'s microphone`
  );
}

function handleIncomingVoiceMod(senderId, pkt) {
  if (!activeRoom?.isGroup || senderId !== activeRoom.hostId) return;
  const targetId = String(pkt.targetId || "");
  const action = String(pkt.action || "MUTE_MIC");
  if (targetId === prefs.anonId && groupVoice.inVoice) {
    groupVoice.isPttPressed = false;
    groupVoice.pttReleaseHoldUntilMs = 0;
    groupVoice.myMicMode = "MUTED";
    groupVoice.myRole = "LISTENER";
    groupVoice.mutedByHost = action === "MUTE_MIC";
    groupVoiceEngine.releaseMicCapture();
    syncMyParticipantRecord();
    broadcastMyVoiceState();
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
    showToast(
      action === "DEMOTE_LISTENER"
        ? "Host moved you to listen-only"
        : "Host muted your microphone"
    );
    return;
  }
  const p = groupVoice.participants.get(targetId);
  if (p) {
    p.role = "LISTENER";
    p.micMode = "MUTED";
    p.speaking = false;
    if (action === "MUTE_MIC") p.mutedByHost = true;
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
  }
}

function syncMyParticipantRecord() {
  if (!groupVoice.inVoice) {
    groupVoice.participants.delete(prefs.anonId);
    return;
  }
  groupVoice.participants.set(prefs.anonId, {
    anonId: prefs.anonId,
    alias: myGroupAlias(),
    colorIndex: myGroupColorIndex(),
    role: groupVoice.myRole,
    micMode: groupVoice.myMicMode,
    pitchPreset: groupVoice.myPitchPreset,
    speaking: Boolean(
      groupVoice.myRole === "SPEAKER" &&
        !groupVoice.mutedByHost &&
        Date.now() < groupVoice.mySpeakingUntilMs
    ),
    audioLevel: groupVoice.myAudioLevel,
    speakingUntilMs: groupVoice.mySpeakingUntilMs,
    mutedByHost: groupVoice.mutedByHost,
    transport: "LOCAL",
    updatedAtMs: Date.now(),
  });
}

async function refreshVoiceOutputSinkOptions() {
  const select = document.getElementById("gvOutputSinkSelect");
  if (!select || !navigator.mediaDevices?.enumerateDevices) return;
  const ctx = groupVoiceEngine.ctx;
  if (!ctx || typeof ctx.setSinkId !== "function") {
    select.classList.add("hidden");
    return;
  }
  try {
    const devices = await navigator.mediaDevices.enumerateDevices();
    const outputs = devices.filter((d) => d.kind === "audiooutput");
    if (outputs.length <= 1) {
      select.classList.add("hidden");
      return;
    }
    select.replaceChildren();
    outputs.forEach((dev, idx) => {
      const opt = document.createElement("option");
      opt.value = dev.deviceId;
      opt.textContent = dev.label || `Speaker / Output ${idx + 1}`;
      opt.selected = dev.deviceId === groupVoice.selectedSinkId;
      select.appendChild(opt);
    });
    select.classList.remove("hidden");
  } catch {
    select.classList.add("hidden");
  }
}

function openGroupVoiceModal() {
  if (!activeRoom?.isGroup) return;
  refreshVoiceOutputSinkOptions();
  renderGroupVoiceModal();
  document.getElementById("groupVoiceModal")?.classList.remove("hidden");
}

function renderGroupVoiceModalIfOpen() {
  const modal = document.getElementById("groupVoiceModal");
  if (modal && !modal.classList.contains("hidden")) {
    renderGroupVoiceModal();
  }
}

function renderCircleVoiceBar() {
  const bar = document.getElementById("circleVoiceBar");
  if (!bar) return;
  if (!activeRoom?.isGroup) {
    bar.classList.add("hidden");
    return;
  }
  bar.classList.remove("hidden");

  const idleRow = document.getElementById("cvIdleRow");
  const activeRow = document.getElementById("cvActiveRow");
  const participants = Array.from(groupVoice.participants.values());
  const speakers = participants.filter((p) => p.role === "SPEAKER");
  const totalInVoice = participants.length;

  if (!groupVoice.inVoice) {
    idleRow?.classList.remove("hidden");
    activeRow?.classList.add("hidden");

    const headline = document.getElementById("cvIdleHeadline");
    const countTag = document.getElementById("cvIdleCountTag");
    const subline = document.getElementById("cvIdleSubline");
    const waveBadge = bar.querySelector(".cv-wave-badge");

    if (totalInVoice === 0) {
      if (headline) headline.textContent = "Voice circle";
      if (countTag) {
        countTag.textContent = "OPT-IN";
        countTag.classList.remove("live");
      }
      if (subline) subline.textContent = "Join muted to listen · Open Mic or Hold to Talk";
      waveBadge?.classList.remove("live-pulse");
    } else {
      const liveNames = speakers.slice(0, 2).map((s) => s.alias);
      if (headline) {
        headline.textContent =
          liveNames.length > 0 ? `${liveNames.join(", ")} on stage` : "Voice lounge active";
      }
      if (countTag) {
        countTag.textContent = `${totalInVoice} IN VOICE`;
        countTag.classList.add("live");
      }
      if (subline) {
        subline.textContent = `${speakers.length}/${MAX_GROUP_VOICE_SPEAKERS} speakers · Tap Join Voice to listen in`;
      }
      waveBadge?.classList.add("live-pulse");
    }
    return;
  }

  idleRow?.classList.add("hidden");
  activeRow?.classList.remove("hidden");

  const cluster = document.getElementById("cvAvatarCluster");
  if (cluster) {
    cluster.replaceChildren();
    const ordered = [...speakers, ...participants.filter((p) => p.role !== "SPEAKER")].slice(0, 4);
    for (const p of ordered) {
      const av = document.createElement("span");
      const hue = Number.isFinite(p.colorIndex) ? p.colorIndex % 8 : colorIndexForAnonId(p.anonId);
      av.className = `cv-mini-avatar member-hue-${hue}${p.speaking ? " is-speaking" : ""}`;
      av.dataset.voiceAvatarId = p.anonId;
      av.style.setProperty("--rms-px", `${Math.round((p.audioLevel || 0) * 6)}px`);
      av.textContent = String(p.alias || "S").trim().charAt(0).toUpperCase();
      cluster.appendChild(av);
    }
  }

  const activeHeadline = document.getElementById("cvActiveHeadline");
  const activeSubline = document.getElementById("cvActiveSubline");
  const capTag = document.getElementById("cvSpeakerCapTag");
  const disguiseTag = document.getElementById("cvDisguiseTag");

  if (capTag) capTag.textContent = `${speakers.length}/${MAX_GROUP_VOICE_SPEAKERS}`;
  if (disguiseTag) {
    disguiseTag.classList.toggle("hidden", groupVoice.myPitchPreset === "NATURAL");
    disguiseTag.textContent =
      groupVoice.myPitchPreset === "VELVET_LOW" ? "LOW PITCH" : "HIGH PITCH";
  }

  if (activeHeadline) {
    if (groupVoice.isDeafened) {
      activeHeadline.textContent = "Deafened";
    } else if (groupVoice.myRole === "SPEAKER" && groupVoice.myMicMode === "OPEN_MIC") {
      activeHeadline.textContent = "Open Mic live";
    } else if (groupVoice.myRole === "SPEAKER" && groupVoice.myMicMode === "PUSH_TO_TALK") {
      activeHeadline.textContent = groupVoice.isPttPressed ? "Transmitting…" : "Push-to-Talk ready";
    } else {
      activeHeadline.textContent = "Listening in";
    }
  }

  if (activeSubline) {
    const activeTalkers = speakers.filter((s) => s.speaking).map((s) => (s.anonId === prefs.anonId ? "You" : s.alias));
    if (activeTalkers.length > 0) {
      activeSubline.textContent = `Speaking: ${activeTalkers.slice(0, 2).join(", ")}${
        activeTalkers.length > 2 ? ` +${activeTalkers.length - 2}` : ""
      }`;
    } else {
      activeSubline.textContent = `${totalInVoice} in voice · Tap for stage, disguise & mixer`;
    }
  }

  const micBtn = document.getElementById("cvMicToggleBtn");
  const micOnIcon = document.getElementById("cvIconMicOn");
  const micOffIcon = document.getElementById("cvIconMicOff");
  const isOpenMic = groupVoice.myRole === "SPEAKER" && groupVoice.myMicMode === "OPEN_MIC";
  micBtn?.classList.toggle("mic-live", isOpenMic);
  micBtn?.classList.toggle("mic-muted", !isOpenMic);
  micOnIcon?.classList.toggle("hidden", !isOpenMic);
  micOffIcon?.classList.toggle("hidden", isOpenMic);

  const pttBtn = document.getElementById("cvPttHoldBtn");
  const pttLbl = document.getElementById("cvPttBtnLabel");
  pttBtn?.classList.toggle("ptt-active", groupVoice.isPttPressed);
  if (pttLbl) pttLbl.textContent = groupVoice.isPttPressed ? "Live" : "Hold";

  const deafBtn = document.getElementById("cvDeafenBtn");
  deafBtn?.classList.toggle("deafened", groupVoice.isDeafened);
  document.getElementById("cvIconSpkOn")?.classList.toggle("hidden", groupVoice.isDeafened);
  document.getElementById("cvIconSpkOff")?.classList.toggle("hidden", !groupVoice.isDeafened);
}

function updateLiveVoiceSpeakingDom() {
  if (!activeRoom?.isGroup) return;
  for (const [anonId, p] of groupVoice.participants.entries()) {
    const px = `${Math.max(1, Math.round((p.audioLevel || 0) * 7))}px`;
    document.querySelectorAll(`[data-voice-avatar-id="${anonId}"]`).forEach((el) => {
      el.classList.toggle("is-speaking", Boolean(p.speaking));
      el.style.setProperty("--rms-px", px);
    });
    document.querySelectorAll(`[data-voice-card-id="${anonId}"]`).forEach((el) => {
      el.classList.toggle("is-speaking", Boolean(p.speaking));
    });
  }

  const duckBadge = document.getElementById("gvDuckStatusBadge");
  if (duckBadge) {
    duckBadge.classList.toggle(
      "hidden",
      !(groupVoice.isDuckingApplied && (isSharedMusicAudible() || activeAmbientSound !== "NONE"))
    );
  }

  if (groupVoice.inVoice) {
    const activeSubline = document.getElementById("cvActiveSubline");
    if (activeSubline) {
      const speakers = Array.from(groupVoice.participants.values()).filter((p) => p.role === "SPEAKER");
      const activeTalkers = speakers
        .filter((s) => s.speaking)
        .map((s) => (s.anonId === prefs.anonId ? "You" : s.alias));
      if (activeTalkers.length > 0) {
        activeSubline.textContent = `Speaking: ${activeTalkers.slice(0, 2).join(", ")}${
          activeTalkers.length > 2 ? ` +${activeTalkers.length - 2}` : ""
        }`;
      } else {
        activeSubline.textContent = `${groupVoice.participants.size} in voice · Tap for stage, disguise & mixer`;
      }
    }
  }
}

function renderGroupVoiceModal() {
  if (!activeRoom?.isGroup) return;
  const participants = Array.from(groupVoice.participants.values());
  const speakers = participants.filter((p) => p.role === "SPEAKER");
  const listeners = participants.filter((p) => p.role !== "SPEAKER");
  const amIHost = activeRoom.hostId === prefs.anonId;

  const spkCountEl = document.getElementById("gvSpeakerCountText");
  if (spkCountEl) spkCountEl.textContent = `${speakers.length}/${MAX_GROUP_VOICE_SPEAKERS}`;

  const grid = document.getElementById("gvSpeakersGrid");
  if (grid) {
    grid.replaceChildren();
    if (speakers.length === 0) {
      const empty = document.createElement("div");
      empty.className = "gv-empty-stage";
      const st = document.createElement("strong");
      st.textContent = "Stage is quiet";
      const sm = document.createElement("small");
      sm.className = "muted";
      sm.textContent = groupVoice.inVoice
        ? "Switch to Open Mic or hold Push-to-Talk below to speak."
        : "Join the voice lounge to listen or claim one of the 6 speaker slots.";
      empty.append(st, sm);
      grid.appendChild(empty);
    } else {
      for (const spk of speakers) {
        const isMe = spk.anonId === prefs.anonId;
        const isHost = spk.anonId === activeRoom.hostId;
        const hue = Number.isFinite(spk.colorIndex) ? spk.colorIndex % 8 : colorIndexForAnonId(spk.anonId);

        const card = document.createElement("div");
        card.className = `gv-speaker-card${spk.speaking ? " is-speaking" : ""}`;
        card.dataset.voiceCardId = spk.anonId;

        const top = document.createElement("div");
        top.className = "gv-speaker-top";

        const orb = document.createElement("div");
        orb.className = `gv-avatar-orb member-hue-${hue}${spk.speaking ? " is-speaking" : ""}`;
        orb.dataset.voiceAvatarId = spk.anonId;
        orb.style.setProperty("--rms-px", `${Math.round((spk.audioLevel || 0) * 7)}px`);
        orb.textContent = String(spk.alias || "S").trim().charAt(0).toUpperCase();

        const info = document.createElement("div");
        info.className = "gv-speaker-info";

        const nameEl = document.createElement("div");
        nameEl.className = `gv-speaker-name member-hue-${hue}`;
        nameEl.textContent = isMe ? `${spk.alias} (You)` : spk.alias;

        const badges = document.createElement("div");
        badges.className = "gv-speaker-badges";
        if (isHost) {
          const b = document.createElement("span");
          b.className = "msg-host-tag";
          b.textContent = "HOST";
          badges.appendChild(b);
        }
        if (spk.pitchPreset && spk.pitchPreset !== "NATURAL") {
          const b = document.createElement("span");
          b.className = "cv-mono-pill disguise";
          b.textContent = spk.pitchPreset === "VELVET_LOW" ? "VELVET" : "MIST";
          badges.appendChild(b);
        }
        const modeTag = document.createElement("span");
        modeTag.className = "cv-mono-pill";
        modeTag.textContent = spk.micMode === "PUSH_TO_TALK" ? "PTT" : "OPEN MIC";
        badges.appendChild(modeTag);

        if (!isMe && groupVoice.inVoice) {
          const trTag = document.createElement("span");
          trTag.className = "cv-mono-pill";
          trTag.textContent = spk.transport === "P2P_RTC" ? "P2P" : "E2EE";
          badges.appendChild(trTag);
        }

        info.append(nameEl, badges);
        top.append(orb, info);
        card.appendChild(top);

        if (!isMe) {
          const volRow = document.createElement("div");
          volRow.className = "gv-vol-row";

          const peerMuted =
            groupVoice.locallyMutedPeers.has(spk.anonId) ||
            activeRoom.mutedPeerIds.has(spk.anonId);
          const curVol = groupVoice.localPeerVolumes.has(spk.anonId)
            ? groupVoice.localPeerVolumes.get(spk.anonId)
            : 1.0;
          const pct = peerMuted ? 0 : Math.round(curVol * 100);

          const muteBtn = document.createElement("button");
          muteBtn.type = "button";
          muteBtn.className = `gv-peer-mute-btn${peerMuted ? " is-muted" : ""}`;
          muteBtn.textContent = peerMuted ? "Muted" : "Mute";
          muteBtn.onclick = () => toggleLocalVoiceMuteForPeer(spk.anonId);

          const slider = document.createElement("input");
          slider.type = "range";
          slider.min = "0";
          slider.max = "150";
          slider.step = "5";
          slider.value = String(pct);
          slider.className = "gv-vol-slider";
          slider.setAttribute("aria-label", `Volume for ${spk.alias}`);

          const pctSpan = document.createElement("span");
          pctSpan.className = "gv-vol-pct";
          pctSpan.textContent = `${pct}%`;

          slider.oninput = (e) => {
            const v = Number(e.target.value || 100);
            pctSpan.textContent = `${v}%`;
            setLocalVoiceVolumeForPeer(spk.anonId, v);
          };

          volRow.append(muteBtn, slider, pctSpan);
          card.appendChild(volRow);

          if (amIHost) {
            const hostRow = document.createElement("div");
            hostRow.className = "gv-host-actions";

            const hMute = document.createElement("button");
            hMute.type = "button";
            hMute.className = "gv-host-btn warn";
            hMute.textContent = "Mute mic";
            hMute.onclick = () => hostModerateVoiceSpeaker(spk.anonId, "MUTE_MIC");

            const hDemote = document.createElement("button");
            hDemote.type = "button";
            hDemote.className = "gv-host-btn";
            hDemote.textContent = "To listener";
            hDemote.onclick = () => hostModerateVoiceSpeaker(spk.anonId, "DEMOTE_LISTENER");

            hostRow.append(hMute, hDemote);
            card.appendChild(hostRow);
          }
        }

        grid.appendChild(card);
      }
    }
  }

  const listenersWrap = document.getElementById("gvListenersWrap");
  const listenersList = document.getElementById("gvListenersList");
  const listenerCountEl = document.getElementById("gvListenerCountText");
  if (listenersWrap && listenersList) {
    if (listeners.length === 0) {
      listenersWrap.classList.add("hidden");
    } else {
      listenersWrap.classList.remove("hidden");
      if (listenerCountEl) listenerCountEl.textContent = String(listeners.length);
      listenersList.replaceChildren();
      for (const l of listeners) {
        const hue = Number.isFinite(l.colorIndex) ? l.colorIndex % 8 : colorIndexForAnonId(l.anonId);
        const chip = document.createElement("span");
        chip.className = "gv-listener-chip";
        const dot = document.createElement("span");
        dot.className = `member-color-dot member-dot-${hue}`;
        const txt = document.createElement("span");
        txt.textContent = l.anonId === prefs.anonId ? `${l.alias} (You)` : l.alias;
        chip.append(dot, txt);
        listenersList.appendChild(chip);
      }
    }
  }

  document.querySelectorAll("#gvMicModeSegment .seg-btn").forEach((btn) => {
    const mode = btn.dataset.vmode;
    const activeMode = !groupVoice.inVoice
      ? "MUTED"
      : groupVoice.myRole === "SPEAKER"
      ? groupVoice.myMicMode
      : "MUTED";
    btn.classList.toggle("selected", mode === activeMode);
  });

  const modalPttRow = document.getElementById("gvModalPttRow");
  const modalPttBtn = document.getElementById("gvModalPttBtn");
  const modalPttLbl = document.getElementById("gvModalPttLabel");
  const showModalPtt = groupVoice.inVoice && groupVoice.myMicMode === "PUSH_TO_TALK";
  modalPttRow?.classList.toggle("hidden", !showModalPtt);
  modalPttBtn?.classList.toggle("ptt-active", groupVoice.isPttPressed);
  if (modalPttLbl) {
    modalPttLbl.textContent = groupVoice.isPttPressed ? "Transmitting live…" : "Hold to Talk";
  }

  document.querySelectorAll("#gvPitchSegment .seg-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.vpitch === groupVoice.myPitchPreset);
  });

  const cleanBtn = document.getElementById("gvCleanAudioBtn");
  if (cleanBtn) cleanBtn.textContent = groupVoice.cleanAudioEnabled ? "On" : "Off";

  const deafBtn = document.getElementById("gvModalDeafenBtn");
  const outDesc = document.getElementById("gvOutputDesc");
  if (deafBtn) deafBtn.textContent = groupVoice.isDeafened ? "Deafened" : "Speaker On";
  if (outDesc) {
    outDesc.textContent = groupVoice.isDeafened
      ? "Incoming voice muted on your device"
      : "Speaker / headphones active · Music auto-ducks on speech";
  }

  const primaryBtn = document.getElementById("gvPrimaryActionBtn");
  if (primaryBtn) {
    if (groupVoice.inVoice) {
      primaryBtn.textContent = "Leave voice lounge";
      primaryBtn.className = "danger-outline-btn full-w";
    } else {
      primaryBtn.textContent = "Join voice lounge (muted)";
      primaryBtn.className = "primary-cta full-w center-cta";
    }
  }
}

function isWindowActivelyFocused() {
  if (document.visibilityState !== "visible") return false;
  if (typeof document.hasFocus === "function") {
    return document.hasFocus();
  }
  return true;
}

function isChatActivelyViewed() {
  if (!activeRoom) return false;
  const chatEl = document.getElementById("viewChat");
  if (!chatEl || !chatEl.classList.contains("active")) return false;
  return isWindowActivelyFocused();
}

function resetUnreadTabBadge() {
  unreadBackgroundCount = 0;
  document.title = BASE_DOCUMENT_TITLE;
}

function triggerBrowserNotification({ title, body, tag = "talkstrangers-chat", isMatch = false }) {
  const inBg = !isWindowActivelyFocused();
  if (isMatch) {
    notifSounds.playMatchFound();
  } else {
    notifSounds.playIncomingMessage(inBg);
  }

  if (!inBg) return;

  unreadBackgroundCount += 1;
  document.title = `(${unreadBackgroundCount}) ${title} — TalkStrangers`;

  if (!prefs.notificationsEnabled) return;
  if (!("Notification" in window) || Notification.permission !== "granted") return;

  try {
    const n = new Notification(title, {
      body: String(body || "").slice(0, 180),
      icon: "./favicon.svg",
      badge: "./favicon.svg",
      tag,
      renotify: true,
      silent: true, // Our WebAudio chime plays clean cross-platform sound without OS double-beep
    });
    n.onclick = () => {
      try {
        window.focus();
      } catch {}
      n.close();
      resetUnreadTabBadge();
      if (activeRoom) {
        switchView("viewChat");
        emitSeenForLatestIncomingIfVisible();
      }
    };
  } catch {}
}

async function maybePromptNotificationPermissionOnce() {
  if (!("Notification" in window)) return;
  if (!prefs.notificationsEnabled) return;
  if (Notification.permission === "default" && !prefs.notifAskedOnce) {
    prefs.notifAskedOnce = true;
    savePrefs();
    try {
      await Notification.requestPermission();
      syncNotificationUiControls();
    } catch {}
  }
}

async function toggleOrRequestNotifications() {
  notifSounds.unlock();
  if (!("Notification" in window)) {
    prefs.soundEnabled = !prefs.soundEnabled;
    savePrefs();
    syncNotificationUiControls();
    if (prefs.soundEnabled) notifSounds.playIncomingMessage(false);
    showToast(prefs.soundEnabled ? "Notification sounds enabled" : "Notification sounds muted");
    return;
  }

  if (Notification.permission === "default") {
    try {
      const result = await Notification.requestPermission();
      prefs.notifAskedOnce = true;
      if (result === "granted") {
        prefs.notificationsEnabled = true;
        prefs.soundEnabled = true;
        savePrefs();
        syncNotificationUiControls();
        notifSounds.playMatchFound();
        showToast("Web notifications & sounds enabled");
      } else {
        savePrefs();
        syncNotificationUiControls();
        showToast("Browser notifications blocked — sounds remain active");
      }
    } catch {}
    return;
  }

  if (Notification.permission === "denied") {
    prefs.soundEnabled = !prefs.soundEnabled;
    savePrefs();
    syncNotificationUiControls();
    if (prefs.soundEnabled) notifSounds.playIncomingMessage(false);
    showToast(
      prefs.soundEnabled
        ? "Sound chimes ON (allow browser notifications via address bar lock icon)"
        : "Notification sounds muted"
    );
    return;
  }

  // Permission is "granted" — toggle notifications cleanly
  prefs.notificationsEnabled = !prefs.notificationsEnabled;
  savePrefs();
  syncNotificationUiControls();
  if (prefs.notificationsEnabled) {
    notifSounds.playIncomingMessage(false);
    showToast("Web notifications ON");
  } else {
    showToast("Web notifications paused");
  }
}

function toggleNotificationSoundsOnly() {
  notifSounds.unlock();
  prefs.soundEnabled = !prefs.soundEnabled;
  savePrefs();
  syncNotificationUiControls();
  if (prefs.soundEnabled) {
    notifSounds.playIncomingMessage(false);
    showToast("Notification sounds ON");
  } else {
    showToast("Notification sounds OFF");
  }
}

function syncNotificationUiControls() {
  const supported = "Notification" in window;
  const perm = supported ? Notification.permission : "unsupported";
  const notifLive = supported && perm === "granted" && prefs.notificationsEnabled;
  const anyAlertActive = notifLive || prefs.soundEnabled;

  for (const prefix of ["topbar", "chat"]) {
    const onIcon = document.getElementById(`${prefix}BellOn`);
    const offIcon = document.getElementById(`${prefix}BellOff`);
    const dot = document.getElementById(`${prefix}NotifDot`);
    if (onIcon && offIcon) {
      onIcon.classList.toggle("hidden", !anyAlertActive);
      offIcon.classList.toggle("hidden", anyAlertActive);
    }
    if (dot) {
      dot.classList.toggle("hidden", !notifLive);
    }
  }

  const descEl = document.getElementById("notifPermissionDesc");
  const btnEl = document.getElementById("settingsNotifBtn");
  if (descEl && btnEl) {
    if (!supported) {
      descEl.textContent = "Not supported in this browser";
      btnEl.textContent = "Unavailable";
      btnEl.disabled = true;
    } else if (perm === "denied") {
      descEl.textContent = "Blocked in browser — click lock/tune icon in address bar to allow";
      btnEl.textContent = "Blocked";
    } else if (perm === "default") {
      descEl.textContent = "Get desktop alerts when matched or messaged in another tab";
      btnEl.textContent = "Enable";
    } else if (prefs.notificationsEnabled) {
      descEl.textContent = "Active — desktop alerts when tab is in the background";
      btnEl.textContent = "On";
    } else {
      descEl.textContent = "Paused — click to resume background alerts";
      btnEl.textContent = "Off";
    }
  }

  const soundDesc = document.getElementById("soundModeDesc");
  const soundBtn = document.getElementById("settingsSoundBtn");
  if (soundDesc && soundBtn) {
    soundDesc.textContent = prefs.soundEnabled
      ? "Chimes active for incoming messages, replies & matches"
      : "Muted — silent chat & notifications";
    soundBtn.textContent = prefs.soundEnabled ? "On" : "Off";
  }
}

function myGroupAlias() {
  return sanitizeNickname(prefs.nickname) || autoAliasForAnonId(prefs.anonId);
}

function myGroupColorIndex() {
  return colorIndexForAnonId(prefs.anonId);
}

function resolveGroupSenderAlias(senderId, fallbackAlias = "") {
  if (!senderId) return fallbackAlias || "Stranger";
  if (senderId === prefs.anonId) return myGroupAlias();
  if (activeRoom?.isGroup && activeRoom.members?.has(senderId)) {
    return activeRoom.members.get(senderId).alias || fallbackAlias || autoAliasForAnonId(senderId);
  }
  return fallbackAlias || (activeRoom?.isGroup ? autoAliasForAnonId(senderId) : "Stranger");
}

function setReplyTarget(msg) {
  if (!msg || !activeRoom || msg.kind === "SYSTEM") return;
  const snippet = humanPreviewFor(msg.kind, msg.text).replace(/\s+/g, " ").trim().slice(0, 160);
  if (!snippet) return;
  const sId = msg.senderId || (msg.isMine ? prefs.anonId : activeRoom.peerId || "peer");
  const sAlias = activeRoom.isGroup
    ? resolveGroupSenderAlias(sId, msg.senderAlias)
    : msg.isMine
    ? "You"
    : "Stranger";
  activeReplyTarget = {
    id: msg.id,
    text: snippet,
    senderId: sId,
    senderAlias: sAlias,
    isMine: Boolean(msg.isMine),
  };
  renderReplyComposerBar();
  const input = document.getElementById("messageInput");
  if (input) input.focus();
}

function clearReplyTarget() {
  activeReplyTarget = null;
  renderReplyComposerBar();
}

function renderReplyComposerBar() {
  const bar = document.getElementById("replyPreviewBar");
  if (!bar) return;
  if (!activeReplyTarget) {
    bar.classList.add("hidden");
    return;
  }
  const authorEl = document.getElementById("replyPreviewAuthor");
  const snippetEl = document.getElementById("replyPreviewSnippet");
  if (authorEl) {
    if (activeReplyTarget.isMine) {
      authorEl.textContent = "Replying to yourself";
    } else if (activeRoom?.isGroup && activeReplyTarget.senderAlias) {
      authorEl.textContent = `Replying to ${activeReplyTarget.senderAlias}`;
    } else {
      authorEl.textContent = "Replying to Stranger";
    }
  }
  if (snippetEl) {
    snippetEl.textContent = activeReplyTarget.text;
  }
  bar.classList.remove("hidden");
}

function scrollToQuotedMessage(targetMsgId, containerEl) {
  if (!targetMsgId) return;
  const scope = containerEl || document.getElementById("messagesList");
  if (!scope) return;
  const target = Array.from(scope.querySelectorAll("[data-msg-id]")).find(
    (el) => el.dataset.msgId === targetMsgId
  );
  if (!target) return;
  target.scrollIntoView({ behavior: "smooth", block: "center" });
  target.classList.remove("msg-highlight-pulse");
  void target.offsetWidth;
  target.classList.add("msg-highlight-pulse");
  setTimeout(() => target.classList.remove("msg-highlight-pulse"), 1300);
}

async function emitSeenForLatestIncomingIfVisible() {
  if (!isChatActivelyViewed()) return;
  let latestIncoming = null;
  for (let i = activeMessages.length - 1; i >= 0; i--) {
    const candidate = activeMessages[i];
    if (!candidate.isMine && candidate.kind !== "SYSTEM") {
      latestIncoming = candidate;
      break;
    }
  }
  if (!latestIncoming) return;
  const ts = Number(latestIncoming.ts || 0);
  if (ts <= myLastAckedIncomingTs) return;

  if (activeRoom?.isGroup) {
    const now = Date.now();
    if (now - lastGroupSeenEmitMs < 1100) {
      setTimeout(() => emitSeenForLatestIncomingIfVisible(), 1150 - (now - lastGroupSeenEmitMs));
      return;
    }
    lastGroupSeenEmitMs = now;
    myLastAckedIncomingTs = ts;
    await publishRoomEncrypted({
      type: "GROUP_SEEN",
      senderId: prefs.anonId,
      senderAlias: myGroupAlias(),
      messageId: latestIncoming.id,
      seenUpToTs: ts,
      seenAt: now,
    });
    return;
  }

  myLastAckedIncomingTs = ts;
  await publishRoomEncrypted({
    type: "MSG_SEEN",
    senderId: prefs.anonId,
    messageId: latestIncoming.id,
    seenUpToTs: ts,
    seenAt: Date.now(),
  });
}

function formatInstagramSeenLabel(seenAtMs) {
  if (!seenAtMs) return "Seen";
  const diffSec = Math.max(0, Math.floor((Date.now() - seenAtMs) / 1000));
  if (diffSec < 45) return "Seen just now";
  const mins = Math.floor(diffSec / 60);
  if (mins < 60) return `Seen ${mins}m ago`;
  const hrs = Math.floor(mins / 60);
  return `Seen ${hrs}h ago`;
}

function formatGroupSeenLabel(seenPeersList) {
  if (!Array.isArray(seenPeersList) || seenPeersList.length === 0) return "Sent";
  if (seenPeersList.length === 1) return `Seen by ${seenPeersList[0]}`;
  if (seenPeersList.length === 2) return `Seen by ${seenPeersList[0]}, ${seenPeersList[1]}`;
  return `Seen by ${seenPeersList[0]}, ${seenPeersList[1]} +${seenPeersList.length - 2}`;
}

function loadPrefs() {
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_PREFS_KEY) || "{}");
    const anonId = raw.anonId || `anon_${randomHex(16)}`;
    const loaded = {
      anonId,
      nickname: sanitizeNickname(raw.nickname || ""),
      darkMode: raw.darkMode !== false,
      region: raw.region || "BANGLADESH",
      language: raw.language || "BOTH",
      topic: raw.topic || "ANY",
      wallpaper: raw.wallpaper || "OBSIDIAN",
      notificationsEnabled: raw.notificationsEnabled !== false,
      soundEnabled: raw.soundEnabled !== false,
      notifAskedOnce: Boolean(raw.notifAskedOnce),
      totalChats: Number(raw.totalChats || 0),
      blockedIds: Array.isArray(raw.blockedIds) ? raw.blockedIds : [],
      recentCodes: Array.isArray(raw.recentCodes) ? raw.recentCodes : [],
    };
    localStorage.setItem(STORAGE_PREFS_KEY, JSON.stringify(loaded));
    return loaded;
  } catch {
    return {
      anonId: `anon_${randomHex(16)}`,
      nickname: "",
      darkMode: true,
      region: "BANGLADESH",
      language: "BOTH",
      topic: "ANY",
      wallpaper: "OBSIDIAN",
      notificationsEnabled: true,
      soundEnabled: true,
      notifAskedOnce: false,
      totalChats: 0,
      blockedIds: [],
      recentCodes: [],
    };
  }
}

function savePrefs() {
  localStorage.setItem(STORAGE_PREFS_KEY, JSON.stringify(prefs));
}

function resetSharedMusicState() {
  musicController.stopAll();
  sharedMusic = {
    activeTrack: null,
    isPlaying: false,
    anchorPositionSec: 0,
    anchorEpochMs: 0,
    initiatedByMe: false,
    hasJoinedListening: false,
    peerListening: false,
    inviteDismissedForTrackId: null,
    isLocallyMuted: false,
    isExpanded: false,
    embedErrorCode: null,
  };
  attemptedWebEmbedFallbacks.clear();
}

function resetRitualsMemory() {
  activeBlindCards = [];
  activeTrustCapsules = [];
  sentBlindReveals.clear();
  sentCapsuleOpens.clear();
  respondingBlindCardId = null;
  unlockingCapsuleId = null;
  sketchStrokes = [];
  peerSketchOpen = false;
  peerSketchCursor = null;
  drawingStroke = null;
  activeAmbientSound = "NONE";
  isAmbientMutedLocally = false;
  activeReplyTarget = null;
  peerLastSeenTs = 0;
  peerLastSeenMsgId = "";
  peerSeenAtMs = 0;
  myLastAckedIncomingTs = 0;
  lastGroupSeenEmitMs = 0;
  groupSeenByPeer.clear();
  groupTypingPeers.clear();
  groupMusicListeners.clear();
  hideMentionSuggestions();
  renderReplyComposerBar();
  resetGroupVoiceState(true);
  resetSharedMusicState();
  ambientAudio.update("NONE", false, false);
  closeAllRitualSheets();
  renderNowPlayingBar();
  syncAmbientControls();
  syncSketchIndicators();
}

function closeAllRitualSheets() {
  document.getElementById("icebreakerModal")?.classList.add("hidden");
  document.getElementById("blindCardModal")?.classList.add("hidden");
  document.getElementById("trustCapsuleModal")?.classList.add("hidden");
  document.getElementById("sketchpadModal")?.classList.add("hidden");
  document.getElementById("ambientModal")?.classList.add("hidden");
  document.getElementById("musicDeckModal")?.classList.add("hidden");
  document.getElementById("createGroupModal")?.classList.add("hidden");
  document.getElementById("groupMembersModal")?.classList.add("hidden");
  document.getElementById("groupVoiceModal")?.classList.add("hidden");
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
    viewId === "viewGroups" ||
    viewId === "viewReconnect" ||
    viewId === "viewSettings" ||
    (viewId === "viewVault" && !activeVaultSession);

  document.getElementById("mainTopbar").classList.toggle("hidden", !isPrimaryTab);
  document.getElementById("bottomNav").classList.toggle("hidden", !isPrimaryTab);

  document.querySelectorAll("#bottomNav .nav-tab").forEach((btn) => {
    btn.classList.toggle("active", btn.dataset.nav === viewId);
  });

  if (viewId === "viewGroups") {
    renderGroupsHub();
  }

  if (viewId === "viewChat") {
    resetUnreadTabBadge();
    emitSeenForLatestIncomingIfVisible();
  }
}

// ============================================================================
// 6. LIVE RELAY BOOTSTRAP & PROTOCOL HANDLERS (1-ON-1 + GROUP CIRCLES)
// ============================================================================
function inboxTopic() {
  return `${TOPIC_PREFIX}/inbox/${prefs.anonId}`;
}

function roomTopic(roomId) {
  return `${TOPIC_PREFIX}/room/${roomId}`;
}

function groupRoomTopic(roomId) {
  return `${TOPIC_PREFIX}/groom/${roomId}`;
}

function groupCodeTopic(code) {
  return `${TOPIC_PREFIX}/groupcode/${code}`;
}

function activeRoomTopic(room = activeRoom) {
  if (!room) return "";
  return room.isGroup ? groupRoomTopic(room.id) : roomTopic(room.id);
}

async function publishRoomEncrypted(plainObj) {
  if (!activeRoom) return false;
  const env = await encryptRoomPacket(activeRoom.roomKey, plainObj);
  return mqtt.publish(activeRoomTopic(activeRoom), env);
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
      if (connected) {
        maybeHandleUrlGroupDeepLink();
      }
    }
  );
  mqtt.connect();
  mqtt.subscribe(inboxTopic());
  mqtt.subscribe(GROUP_DIR_TOPIC);

  clearInterval(directoryPruneTimer);
  directoryPruneTimer = setInterval(() => pruneStaleGroupDirectory(), 3000);
}

function startLobbySearch() {
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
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
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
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

function cancelPendingGroupJoin() {
  clearTimeout(quickJoinScanTimer);
  quickJoinScanTimer = null;
  if (pendingGroupJoin) {
    clearInterval(pendingGroupJoin.retryTimer);
    clearTimeout(pendingGroupJoin.timeoutTimer);
    if (pendingGroupJoin.seekTopic) {
      mqtt?.unsubscribe(pendingGroupJoin.seekTopic);
    }
    pendingGroupJoin = null;
  }
}

function cancelSearch() {
  clearInterval(beaconTimer);
  clearInterval(clockInterval);
  cancelPendingGroupJoin();
  activeTicketId = null;
  seekReconnectCode = null;
  pendingProposal = null;
  mqtt?.unsubscribe(LOBBY_TOPIC);
  if (activeReconnectTopic) {
    mqtt?.unsubscribe(activeReconnectTopic);
    activeReconnectTopic = null;
  }
}

function stopGroupHostingAndTimers(room, notifyDirectoryClose = false) {
  clearInterval(groupHeartbeatTimer);
  groupHeartbeatTimer = null;
  if (activeHostedCodeTopic) {
    mqtt?.unsubscribe(activeHostedCodeTopic);
    activeHostedCodeTopic = null;
  }
  if (notifyDirectoryClose && room?.isGroup && room.isPublic && room.hostId === prefs.anonId && (room.members?.size || 1) <= 1) {
    mqtt?.publish(
      GROUP_DIR_TOPIC,
      JSON.stringify({
        type: "GROUP_BEACON_CLOSE",
        roomId: room.id,
        hostId: prefs.anonId,
      })
    );
    publicGroupsDirectory.delete(room.id);
    renderPublicGroupsDirectory();
  }
}

function stopActiveSession(notifyLeave) {
  cancelSearch();
  resetRitualsMemory();
  if (activeRoom) {
    const r = activeRoom;
    activeRoom = null;
    if (r.isGroup) {
      stopGroupHostingAndTimers(r, notifyLeave);
      if (notifyLeave) {
        encryptRoomPacket(r.roomKey, {
          type: "GROUP_LEAVE",
          senderId: prefs.anonId,
          alias: myGroupAlias(),
          ts: Date.now(),
        }).then((env) => {
          mqtt?.publish(groupRoomTopic(r.id), env);
        });
      }
      mqtt?.unsubscribe(groupRoomTopic(r.id));
    } else {
      if (notifyLeave) {
        encryptRoomPacket(r.roomKey, { type: "LEAVE", senderId: prefs.anonId }).then((env) => {
          mqtt?.publish(roomTopic(r.id), env);
        });
      }
      mqtt?.unsubscribe(roomTopic(r.id));
    }
  }
}

async function handleRelayPacket(topic, payloadStr) {
  if (topic === GROUP_DIR_TOPIC) {
    handleGroupDirectoryPacket(payloadStr);
  } else if (
    activeHostedCodeTopic &&
    topic === activeHostedCodeTopic &&
    activeRoom?.isGroup &&
    activeRoom.hostId === prefs.anonId
  ) {
    handleGroupCodeSeekPacket(payloadStr);
  } else if (topic === LOBBY_TOPIC && activeTicketId && !activeRoom && !seekReconnectCode) {
    handleLobbySeek(payloadStr);
  } else if (topic === activeReconnectTopic && activeTicketId && !activeRoom && seekReconnectCode) {
    handleReconnectSeek(payloadStr);
  } else if (topic === inboxTopic()) {
    handleInbox(payloadStr);
  } else if (activeRoom?.isGroup && topic === groupVoiceTopic(activeRoom.id)) {
    handleIncomingGroupVoiceTopicPacket(payloadStr);
  } else if (activeRoom && topic === activeRoomTopic(activeRoom)) {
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

let urlGroupDeepLinkHandled = false;

function maybeHandleUrlGroupDeepLink() {
  if (urlGroupDeepLinkHandled) return;
  try {
    const url = new URL(window.location.href);
    const rawCode = url.searchParams.get("group") || url.searchParams.get("circle");
    if (!rawCode) return;
    urlGroupDeepLinkHandled = true;
    const clean = normalizeCode(rawCode);
    url.searchParams.delete("group");
    url.searchParams.delete("circle");
    window.history.replaceState({}, "", url.pathname + (url.search ? url.search : "") + url.hash);
    if (clean.length === 6 && !activeRoom) {
      const input = document.getElementById("joinGroupCodeInput");
      if (input) input.value = clean;
      switchView("viewGroups");
      setTimeout(() => startJoinGroupByCode(clean), 220);
    }
  } catch {}
}

function updateNavGroupsBadge() {
  const navLbl = document.getElementById("navGroupsLabel");
  if (!navLbl) return;
  const count = publicGroupsDirectory.size;
  navLbl.textContent = count > 0 ? `Groups (${count})` : "Groups";
}

function pruneStaleGroupDirectory() {
  const now = Date.now();
  let changed = false;
  for (const [roomId, item] of publicGroupsDirectory.entries()) {
    if (now - (item.lastSeenMs || 0) > 12000) {
      publicGroupsDirectory.delete(roomId);
      changed = true;
    }
  }
  if (changed) {
    updateNavGroupsBadge();
    if (document.getElementById("viewGroups")?.classList.contains("active")) {
      renderPublicGroupsDirectory();
    }
  }
}

function handleGroupDirectoryPacket(payloadStr) {
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (!data || typeof data !== "object") return;
  if (data.type === "GROUP_BEACON_CLOSE" && data.roomId) {
    if (publicGroupsDirectory.delete(String(data.roomId))) {
      updateNavGroupsBadge();
      if (document.getElementById("viewGroups")?.classList.contains("active")) {
        renderPublicGroupsDirectory();
      }
    }
    return;
  }
  if (data.type !== "GROUP_BEACON" || !data.roomId || !data.groupCode || !data.hostId) return;
  if (prefs.blockedIds.includes(data.hostId)) return;

  const roomId = String(data.roomId);
  const maxMembers = Math.max(3, Math.min(12, Number(data.maxMembers || 8)));
  const memberCount = Math.max(1, Math.min(maxMembers, Number(data.memberCount || 1)));
  const voiceCount = Math.max(0, Math.min(maxMembers, Number(data.voiceCount || 0)));
  publicGroupsDirectory.set(roomId, {
    roomId,
    groupCode: normalizeCode(data.groupCode),
    title: String(data.title || "Midnight Circle").slice(0, 48),
    region: String(data.region || "GLOBAL"),
    language: String(data.language || "BOTH"),
    topic: String(data.topic || "ANY"),
    hostId: String(data.hostId),
    hostAlias: sanitizeNickname(data.hostAlias) || autoAliasForAnonId(data.hostId),
    maxMembers,
    memberCount,
    voiceCount,
    activeMusicTitle: String(data.activeMusicTitle || "").slice(0, 90),
    activeGame: String(data.activeGame || "NONE"),
    lastSeenMs: Date.now(),
  });
  updateNavGroupsBadge();
  if (document.getElementById("viewGroups")?.classList.contains("active")) {
    renderPublicGroupsDirectory();
  }
}

function handleGroupCodeSeekPacket(payloadStr) {
  if (!activeRoom?.isGroup || activeRoom.hostId !== prefs.anonId) return;
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (data?.type !== "GROUP_CODE_SEEK" || !data.requesterId || !data.reqId) return;
  handleGroupJoinRequestAsHost({
    reqId: String(data.reqId),
    roomId: activeRoom.id,
    groupCode: activeRoom.reconnectCode,
    requesterId: String(data.requesterId),
    alias: String(data.alias || ""),
    colorIndex: Number(data.colorIndex ?? colorIndexForAnonId(data.requesterId)),
  });
}

function serializeGroupMembersForWire(room) {
  const arr = [];
  for (const m of room.members.values()) {
    arr.push({
      anonId: m.anonId,
      alias: m.alias,
      colorIndex: m.colorIndex,
      joinedAtMs: m.joinedAtMs,
      isHost: m.anonId === room.hostId,
    });
  }
  return arr;
}

function handleGroupJoinRequestAsHost(req) {
  if (!activeRoom?.isGroup || activeRoom.hostId !== prefs.anonId) return;
  const requesterId = String(req.requesterId || "");
  const reqId = String(req.reqId || "");
  if (!requesterId || !reqId || requesterId === prefs.anonId) return;
  if (req.roomId && req.roomId !== activeRoom.id) return;
  if (req.groupCode && normalizeCode(req.groupCode) !== activeRoom.reconnectCode) return;

  const targetInbox = `${TOPIC_PREFIX}/inbox/${requesterId}`;
  if (activeRoom.bannedIds.has(requesterId) || prefs.blockedIds.includes(requesterId)) {
    mqtt.publish(
      targetInbox,
      JSON.stringify({
        type: "GROUP_JOIN_REJECT",
        reqId,
        roomId: activeRoom.id,
        groupCode: activeRoom.reconnectCode,
        reason: "BANNED",
      })
    );
    return;
  }

  const alreadyMember = activeRoom.members.has(requesterId);
  if (!alreadyMember && activeRoom.members.size >= activeRoom.maxMembers) {
    mqtt.publish(
      targetInbox,
      JSON.stringify({
        type: "GROUP_JOIN_REJECT",
        reqId,
        roomId: activeRoom.id,
        groupCode: activeRoom.reconnectCode,
        reason: "FULL",
      })
    );
    return;
  }

  const now = Date.now();
  for (const [k, ts] of acceptedJoinReqCache.entries()) {
    if (now - ts > 30000) acceptedJoinReqCache.delete(k);
  }
  const existing = activeRoom.members.get(requesterId);
  const cleanAlias = sanitizeNickname(req.alias) || autoAliasForAnonId(requesterId);
  activeRoom.members.set(requesterId, {
    anonId: requesterId,
    alias: cleanAlias,
    colorIndex: colorIndexForAnonId(requesterId),
    joinedAtMs: existing ? existing.joinedAtMs : now,
    lastHeartbeatMs: now,
    isHost: false,
  });
  activeRoom.peakMembers = Math.max(Number(activeRoom.peakMembers || 1), activeRoom.members.size);
  acceptedJoinReqCache.set(reqId, now);

  const acceptPayload = {
    type: "GROUP_JOIN_ACCEPT",
    reqId,
    roomId: activeRoom.id,
    groupCode: activeRoom.reconnectCode,
    title: activeRoom.title,
    isPublic: Boolean(activeRoom.isPublic),
    region: activeRoom.region,
    language: activeRoom.language,
    topic: activeRoom.topic,
    maxMembers: activeRoom.maxMembers,
    hostId: activeRoom.hostId,
    roomKey: activeRoom.roomKey,
    members: serializeGroupMembersForWire(activeRoom),
    bannedIds: Array.from(activeRoom.bannedIds),
    activeGame: activeRoom.activeGame || "NONE",
    gamePromptIndex: Number(activeRoom.gamePromptIndex || 0),
    activeAmbientSound,
    voiceStates: serializeRoomVoiceStatesForAccept(),
    sharedMusic: sharedMusic.activeTrack
      ? {
          track: sharedMusic.activeTrack,
          isPlaying: sharedMusic.isPlaying,
          positionSec: estimatedMusicPositionSec(),
          updatedAtMs: now,
        }
      : null,
  };
  mqtt.publish(targetInbox, JSON.stringify(acceptPayload));
  broadcastPublicGroupBeacon();
  updateChatHeaderStatus();
  if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
    renderGroupMembersModal();
  }
}

function appendSystemGroupNote(text) {
  if (!activeRoom?.isGroup || !text) return;
  activeMessages.push({
    id: `sys_${Date.now()}_${randomHex(4)}`,
    roomId: activeRoom.id,
    senderId: "system",
    senderAlias: "System",
    senderColorIndex: 0,
    isMine: false,
    text: String(text),
    kind: "SYSTEM",
    ts: Date.now(),
    replyTo: null,
  });
  renderChatMessages();
}

function buildNewGroupRoomObject({
  roomId,
  groupCode,
  title,
  isPublic,
  maxMembers,
  topic,
  region,
  language,
  hostId,
  roomKey,
  initialMembers = null,
  bannedIds = [],
  activeGame = "NONE",
  gamePromptIndex = 0,
  initialAmbientSound = "NONE",
  initialSharedMusic = null,
}) {
  const now = Date.now();
  const membersMap = new Map();
  if (Array.isArray(initialMembers) && initialMembers.length > 0) {
    for (const m of initialMembers) {
      if (!m?.anonId) continue;
      const id = String(m.anonId);
      membersMap.set(id, {
        anonId: id,
        alias:
          id === prefs.anonId
            ? myGroupAlias()
            : sanitizeNickname(m.alias) || autoAliasForAnonId(id),
        colorIndex: colorIndexForAnonId(id),
        joinedAtMs: Number(m.joinedAtMs || now),
        lastHeartbeatMs: now,
        isHost: id === hostId,
      });
    }
  }
  if (!membersMap.has(prefs.anonId)) {
    membersMap.set(prefs.anonId, {
      anonId: prefs.anonId,
      alias: myGroupAlias(),
      colorIndex: myGroupColorIndex(),
      joinedAtMs: now,
      lastHeartbeatMs: now,
      isHost: hostId === prefs.anonId,
    });
  }
  return {
    id: roomId,
    isGroup: true,
    title: String(title || "Midnight Circle").slice(0, 48),
    isPublic: Boolean(isPublic),
    maxMembers: Math.max(3, Math.min(12, Number(maxMembers || 8))),
    peakMembers: Math.max(1, membersMap.size),
    hostId,
    peerId: hostId,
    region: region || prefs.region,
    language: language || prefs.language,
    topic: topic || prefs.topic,
    reconnectCode: normalizeCode(groupCode) || randomReturnCode(),
    roomKey,
    activeGame: activeGame || "NONE",
    gamePromptIndex: Number(gamePromptIndex || 0),
    members: membersMap,
    bannedIds: new Set(Array.isArray(bannedIds) ? bannedIds.map(String) : []),
    mutedPeerIds: new Set(),
    voteKicks: new Map(),
    initialAmbientSound,
    initialSharedMusic,
    initialVoiceStates: [],
    createdAt: now,
  };
}

function createAndEnterGroupRoom({ title, isPublic = true, maxMembers = 8, topic = null } = {}) {
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
  stopActiveSession(false);
  showError(null);

  const chosenTopic = topic || prefs.topic || "ANY";
  const cleanTitle =
    String(title || "").trim().slice(0, 48) ||
    DEFAULT_GROUP_TITLES[Math.floor(Math.random() * DEFAULT_GROUP_TITLES.length)];
  const room = buildNewGroupRoomObject({
    roomId: `groom_${Date.now()}_${randomHex(6)}`,
    groupCode: randomReturnCode(),
    title: cleanTitle,
    isPublic,
    maxMembers,
    topic: chosenTopic,
    region: prefs.region,
    language: prefs.language,
    hostId: prefs.anonId,
    roomKey: generateRoomKeyBase64(),
  });
  enterGroupRoom(room, true);
}

function pickBestOpenGroupFromDirectory() {
  const candidates = [];
  const now = Date.now();
  for (const item of publicGroupsDirectory.values()) {
    if (now - (item.lastSeenMs || 0) > 11000) continue;
    if (item.memberCount >= item.maxMembers) continue;
    if (prefs.blockedIds.includes(item.hostId)) continue;
    let score = item.memberCount * 3;
    if (item.topic === prefs.topic && prefs.topic !== "ANY") score += 8;
    if (item.region === prefs.region || item.region === "GLOBAL" || prefs.region === "GLOBAL") score += 4;
    if (item.language === "BOTH" || prefs.language === "BOTH" || item.language === prefs.language) score += 4;
    candidates.push({ item, score });
  }
  candidates.sort((a, b) => b.score - a.score);
  return candidates.length > 0 ? candidates[0].item : null;
}

function startQuickJoinGroup() {
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
  stopActiveSession(false);
  showError(null);

  searchSeconds = 0;
  document.getElementById("searchingHeadline").textContent = "Scanning live circles…";
  document.getElementById("queueTicketLabel").textContent = "QUICK-JOIN CIRCLE";
  document.getElementById("searchTimer").textContent = "00:00";
  renderSearchFilterTags();
  switchView("viewSearching");
  startSearchClock();

  mqtt.connect();
  mqtt.subscribe(inboxTopic());
  mqtt.subscribe(GROUP_DIR_TOPIC);

  const immediate = pickBestOpenGroupFromDirectory();
  if (immediate) {
    requestJoinPublicGroup(immediate, true);
    return;
  }

  quickJoinScanTimer = setTimeout(() => {
    quickJoinScanTimer = null;
    if (activeRoom) return;
    const found = pickBestOpenGroupFromDirectory();
    if (found) {
      requestJoinPublicGroup(found, true);
    } else {
      const autoTitle =
        prefs.topic && prefs.topic !== "ANY" && TOPIC_LABELS[prefs.topic]
          ? `${TOPIC_LABELS[prefs.topic]} Circle`
          : DEFAULT_GROUP_TITLES[Math.floor(Math.random() * DEFAULT_GROUP_TITLES.length)];
      createAndEnterGroupRoom({
        title: autoTitle,
        isPublic: true,
        maxMembers: 8,
        topic: prefs.topic,
      });
    }
  }, 1800);
}

function requestJoinPublicGroup(summary, fallbackCreateOnFail = false) {
  if (!summary?.roomId || !summary?.hostId) return;
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
  stopActiveSession(false);
  showError(null);

  const reqId = `greq_${Date.now()}_${randomHex(6)}`;
  searchSeconds = 0;
  document.getElementById("searchingHeadline").textContent = `Joining ${summary.title}…`;
  document.getElementById("queueTicketLabel").textContent = `CIRCLE #${summary.groupCode}`;
  document.getElementById("searchTimer").textContent = "00:00";
  renderSearchFilterTags();
  switchView("viewSearching");
  startSearchClock();

  mqtt.connect();
  mqtt.subscribe(inboxTopic());

  const sendReq = () => {
    if (!pendingGroupJoin || pendingGroupJoin.reqId !== reqId || activeRoom) return;
    mqtt.publish(
      `${TOPIC_PREFIX}/inbox/${summary.hostId}`,
      JSON.stringify({
        type: "GROUP_JOIN_REQ",
        reqId,
        roomId: summary.roomId,
        groupCode: summary.groupCode,
        requesterId: prefs.anonId,
        alias: myGroupAlias(),
        colorIndex: myGroupColorIndex(),
        ts: Date.now(),
      })
    );
  };

  pendingGroupJoin = {
    reqId,
    mode: "PUBLIC",
    roomId: summary.roomId,
    groupCode: summary.groupCode,
    hostId: summary.hostId,
    fallbackCreateOnFail,
    seekTopic: null,
    retryTimer: setInterval(sendReq, 1400),
    timeoutTimer: setTimeout(() => {
      if (!pendingGroupJoin || pendingGroupJoin.reqId !== reqId || activeRoom) return;
      publicGroupsDirectory.delete(summary.roomId);
      updateNavGroupsBadge();
      cancelSearch();
      if (fallbackCreateOnFail) {
        createAndEnterGroupRoom({
          title: DEFAULT_GROUP_TITLES[Math.floor(Math.random() * DEFAULT_GROUP_TITLES.length)],
          isPublic: true,
          maxMembers: 8,
          topic: prefs.topic,
        });
      } else {
        showToast("Circle host didn't respond — try another or create one");
        switchView("viewGroups");
      }
    }, 5500),
  };
  sendReq();
}

function startJoinGroupByCode(rawCode) {
  ambientAudio.unlock();
  notifSounds.unlock();
  maybePromptNotificationPermissionOnce();
  const cleanCode = normalizeCode(rawCode);
  if (cleanCode.length !== 6) {
    showToast("Enter a 6-character Circle Code");
    return;
  }
  stopActiveSession(false);
  showError(null);

  const reqId = `greq_${Date.now()}_${randomHex(6)}`;
  const seekTopic = groupCodeTopic(cleanCode);
  searchSeconds = 0;
  document.getElementById("searchingHeadline").textContent = `Dialing circle #${cleanCode}…`;
  document.getElementById("queueTicketLabel").textContent = `CIRCLE #${cleanCode}`;
  document.getElementById("searchTimer").textContent = "00:00";
  renderSearchFilterTags();
  switchView("viewSearching");
  startSearchClock();

  mqtt.connect();
  mqtt.subscribe(inboxTopic());

  const sendSeek = () => {
    if (!pendingGroupJoin || pendingGroupJoin.reqId !== reqId || activeRoom) return;
    mqtt.publish(
      seekTopic,
      JSON.stringify({
        type: "GROUP_CODE_SEEK",
        reqId,
        requesterId: prefs.anonId,
        alias: myGroupAlias(),
        colorIndex: myGroupColorIndex(),
        ts: Date.now(),
      })
    );
    for (const dirItem of publicGroupsDirectory.values()) {
      if (dirItem.groupCode === cleanCode && dirItem.hostId) {
        mqtt.publish(
          `${TOPIC_PREFIX}/inbox/${dirItem.hostId}`,
          JSON.stringify({
            type: "GROUP_JOIN_REQ",
            reqId,
            roomId: dirItem.roomId,
            groupCode: cleanCode,
            requesterId: prefs.anonId,
            alias: myGroupAlias(),
            colorIndex: myGroupColorIndex(),
            ts: Date.now(),
          })
        );
      }
    }
  };

  pendingGroupJoin = {
    reqId,
    mode: "CODE",
    roomId: null,
    groupCode: cleanCode,
    hostId: null,
    fallbackCreateOnFail: false,
    seekTopic,
    retryTimer: setInterval(sendSeek, 1500),
    timeoutTimer: setTimeout(() => {
      if (!pendingGroupJoin || pendingGroupJoin.reqId !== reqId || activeRoom) return;
      cancelSearch();
      showToast(`No active circle found on code #${cleanCode}`);
      switchView("viewGroups");
    }, 7500),
  };
  sendSeek();
}

function syncHostCodeSubscription() {
  if (!activeRoom?.isGroup) return;
  const shouldHost = activeRoom.hostId === prefs.anonId;
  const codeTopic = groupCodeTopic(activeRoom.reconnectCode);
  if (shouldHost && activeHostedCodeTopic !== codeTopic) {
    if (activeHostedCodeTopic) mqtt.unsubscribe(activeHostedCodeTopic);
    activeHostedCodeTopic = codeTopic;
    mqtt.subscribe(codeTopic);
  } else if (!shouldHost && activeHostedCodeTopic) {
    mqtt.unsubscribe(activeHostedCodeTopic);
    activeHostedCodeTopic = null;
  }
}

function broadcastPublicGroupBeacon() {
  if (!activeRoom?.isGroup || activeRoom.hostId !== prefs.anonId || !activeRoom.isPublic) return;
  const payload = {
    type: "GROUP_BEACON",
    roomId: activeRoom.id,
    groupCode: activeRoom.reconnectCode,
    title: activeRoom.title,
    region: activeRoom.region,
    language: activeRoom.language,
    topic: activeRoom.topic,
    hostId: prefs.anonId,
    hostAlias: myGroupAlias(),
    maxMembers: activeRoom.maxMembers,
    memberCount: activeRoom.members.size,
    voiceCount: groupVoice.participants.size,
    activeMusicTitle: sharedMusic.activeTrack ? sharedMusic.activeTrack.title : "",
    activeGame: activeRoom.activeGame || "NONE",
    ts: Date.now(),
  };
  mqtt.publish(GROUP_DIR_TOPIC, JSON.stringify(payload));
  handleGroupDirectoryPacket(JSON.stringify(payload));
}

function startGroupHeartbeatAndFailoverLoop() {
  clearInterval(groupHeartbeatTimer);
  syncHostCodeSubscription();
  if (activeRoom?.isGroup && activeRoom.hostId === prefs.anonId && activeRoom.isPublic) {
    broadcastPublicGroupBeacon();
  }
  const tick = async () => {
    if (!activeRoom?.isGroup) return;
    const me = activeRoom.members.get(prefs.anonId);
    if (me) {
      me.alias = myGroupAlias();
      me.lastHeartbeatMs = Date.now();
      me.isHost = activeRoom.hostId === prefs.anonId;
    }
    syncMyParticipantRecord();
    await publishRoomEncrypted({
      type: "GROUP_HEARTBEAT",
      senderId: prefs.anonId,
      alias: myGroupAlias(),
      colorIndex: myGroupColorIndex(),
      joinedAtMs: me ? me.joinedAtMs : activeRoom.createdAt,
      isHost: activeRoom.hostId === prefs.anonId,
      listeningMusic: Boolean(sharedMusic.activeTrack && sharedMusic.hasJoinedListening),
      voice: serializeMyVoiceSummary(),
      ts: Date.now(),
    });
    checkGroupRosterAndHostFailover();
    if (activeRoom?.isGroup && activeRoom.hostId === prefs.anonId) {
      syncHostCodeSubscription();
      if (activeRoom.isPublic) {
        broadcastPublicGroupBeacon();
      }
    }
  };
  groupHeartbeatTimer = setInterval(tick, 3000);
}

function checkGroupRosterAndHostFailover() {
  if (!activeRoom?.isGroup) return;
  const now = Date.now();
  const me = activeRoom.members.get(prefs.anonId);
  if (me) me.lastHeartbeatMs = now;

  let rosterChanged = false;
  for (const [peerId, member] of Array.from(activeRoom.members.entries())) {
    if (peerId === prefs.anonId) continue;
    if (now - (member.lastHeartbeatMs || now) > 10500) {
      activeRoom.members.delete(peerId);
      groupTypingPeers.delete(peerId);
      groupMusicListeners.delete(peerId);
      if (groupVoice.participants.delete(peerId)) {
        groupVoiceEngine.removePeer(peerId);
      }
      rosterChanged = true;
      appendSystemGroupNote(`${member.alias} drifted away`);
    }
  }

  for (const [peerId, tInfo] of Array.from(groupTypingPeers.entries())) {
    if (now > tInfo.expiresAt) {
      groupTypingPeers.delete(peerId);
      rosterChanged = true;
    }
  }

  if (!activeRoom.members.has(activeRoom.hostId)) {
    const sorted = Array.from(activeRoom.members.values()).sort((a, b) => {
      if (a.joinedAtMs !== b.joinedAtMs) return a.joinedAtMs - b.joinedAtMs;
      return a.anonId.localeCompare(b.anonId);
    });
    if (sorted.length > 0) {
      const nextHost = sorted[0];
      activeRoom.hostId = nextHost.anonId;
      for (const m of activeRoom.members.values()) {
        m.isHost = m.anonId === activeRoom.hostId;
      }
      rosterChanged = true;
      syncHostCodeSubscription();
      if (activeRoom.hostId === prefs.anonId) {
        broadcastPublicGroupBeacon();
        appendSystemGroupNote("You are now hosting this circle");
      } else {
        appendSystemGroupNote(`${nextHost.alias} is now hosting this circle`);
      }
    }
  }

  if (rosterChanged) {
    updateChatHeaderStatus();
    renderNowPlayingBar();
    renderCircleVoiceBar();
    renderGroupVoiceModalIfOpen();
    if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
      renderGroupMembersModal();
    }
  }
}

async function hostKickMember(targetId) {
  if (!activeRoom?.isGroup || activeRoom.hostId !== prefs.anonId) return;
  if (!targetId || targetId === prefs.anonId) return;
  const target = activeRoom.members.get(targetId);
  const targetAlias = target ? target.alias : autoAliasForAnonId(targetId);

  activeRoom.bannedIds.add(targetId);
  activeRoom.members.delete(targetId);
  groupTypingPeers.delete(targetId);
  groupMusicListeners.delete(targetId);
  if (groupVoice.participants.delete(targetId)) {
    groupVoiceEngine.removePeer(targetId);
  }

  await publishRoomEncrypted({
    type: "GROUP_MOD_KICK",
    senderId: prefs.anonId,
    senderAlias: myGroupAlias(),
    targetId,
    targetAlias,
    ts: Date.now(),
  });
  appendSystemGroupNote(`${targetAlias} was removed by host`);
  broadcastPublicGroupBeacon();
  updateChatHeaderStatus();
  renderCircleVoiceBar();
  renderGroupVoiceModalIfOpen();
  renderGroupMembersModal();
}

function voteKickThresholdForRoom(room) {
  const activeCount = Math.max(2, room?.members?.size || 2);
  return Math.max(2, Math.ceil((activeCount - 1) / 2));
}

function applyGroupVoteKick(voterId, targetId, targetAliasFallback = "") {
  if (!activeRoom?.isGroup || !voterId || !targetId) return;
  if (!activeRoom.members.has(voterId)) return;
  let voters = activeRoom.voteKicks.get(targetId);
  if (!voters) {
    voters = new Set();
    activeRoom.voteKicks.set(targetId, voters);
  }
  if (voters.has(voterId)) return;
  voters.add(voterId);

  const threshold = voteKickThresholdForRoom(activeRoom);
  const targetAlias = resolveGroupSenderAlias(targetId, targetAliasFallback);

  if (voters.size >= threshold) {
    if (targetId === prefs.anonId) {
      showToast("Removed from circle by group vote");
      finishSession(false);
      return;
    }
    activeRoom.bannedIds.add(targetId);
    activeRoom.members.delete(targetId);
    groupTypingPeers.delete(targetId);
    groupMusicListeners.delete(targetId);
    appendSystemGroupNote(`${targetAlias} was removed by circle vote`);
    if (activeRoom.hostId === prefs.anonId) broadcastPublicGroupBeacon();
    updateChatHeaderStatus();
  } else {
    appendSystemGroupNote(`Vote to remove ${targetAlias} (${voters.size}/${threshold})`);
  }

  if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
    renderGroupMembersModal();
  }
}

async function voteKickMember(targetId) {
  if (!activeRoom?.isGroup || !targetId || targetId === prefs.anonId) return;
  const targetAlias = resolveGroupSenderAlias(targetId);
  await publishRoomEncrypted({
    type: "GROUP_VOTE_KICK",
    senderId: prefs.anonId,
    senderAlias: myGroupAlias(),
    targetId,
    targetAlias,
    ts: Date.now(),
  });
  applyGroupVoteKick(prefs.anonId, targetId, targetAlias);
}

function toggleMuteGroupMember(targetId) {
  if (!activeRoom?.isGroup || !targetId || targetId === prefs.anonId) return;
  const alias = resolveGroupSenderAlias(targetId);
  if (activeRoom.mutedPeerIds.has(targetId)) {
    activeRoom.mutedPeerIds.delete(targetId);
    showToast(`Unmuted ${alias}`);
  } else {
    activeRoom.mutedPeerIds.add(targetId);
    groupTypingPeers.delete(targetId);
    showToast(`Muted ${alias} on your screen`);
  }
  groupVoiceEngine.refreshPeerGain(targetId);
  renderChatMessages();
  updateChatHeaderStatus();
  renderGroupVoiceModalIfOpen();
  if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
    renderGroupMembersModal();
  }
}

function hideMentionSuggestions() {
  const bar = document.getElementById("mentionSuggestBar");
  if (bar) {
    bar.classList.add("hidden");
    bar.replaceChildren();
  }
}

function updateMentionSuggestionsFromInput() {
  const bar = document.getElementById("mentionSuggestBar");
  const input = document.getElementById("messageInput");
  if (!bar || !input || !activeRoom?.isGroup) {
    hideMentionSuggestions();
    return;
  }
  const cursor = input.selectionStart ?? input.value.length;
  const uptoCursor = input.value.slice(0, cursor);
  const match = uptoCursor.match(/(?:^|\s)@([^\s@]{0,22})$/);
  if (!match) {
    hideMentionSuggestions();
    return;
  }
  const query = match[1].toLowerCase();
  const candidates = [];
  for (const m of activeRoom.members.values()) {
    if (m.anonId === prefs.anonId) continue;
    if (activeRoom.mutedPeerIds.has(m.anonId)) continue;
    if (!query || m.alias.toLowerCase().includes(query)) {
      candidates.push(m);
    }
  }
  if (candidates.length === 0) {
    hideMentionSuggestions();
    return;
  }
  bar.replaceChildren();
  for (const member of candidates.slice(0, 8)) {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = "mention-suggest-chip";
    const dot = document.createElement("span");
    dot.className = `member-color-dot member-dot-${member.colorIndex % 8}`;
    const txt = document.createElement("span");
    txt.textContent = `@${member.alias}`;
    chip.append(dot, txt);
    chip.onclick = () => insertMentionIntoInput(member);
    bar.appendChild(chip);
  }
  bar.classList.remove("hidden");
}

function insertMentionIntoInput(member) {
  const input = document.getElementById("messageInput");
  if (!input || !member) return;
  const cursor = input.selectionStart ?? input.value.length;
  const before = input.value.slice(0, cursor);
  const after = input.value.slice(cursor);
  const replacedBefore = before.replace(/(^|\s)@([^\s@]{0,22})$/, `$1@${member.alias} `);
  input.value = replacedBefore + after;
  const nextPos = replacedBefore.length;
  input.focus();
  try {
    input.setSelectionRange(nextPos, nextPos);
  } catch {}
  hideMentionSuggestions();
}

function extractMentionIdsFromText(text) {
  if (!activeRoom?.isGroup || !text || !text.includes("@")) return [];
  const lower = text.toLowerCase();
  const ids = [];
  for (const m of activeRoom.members.values()) {
    if (m.anonId === prefs.anonId) continue;
    const token = `@${m.alias.toLowerCase()}`;
    if (lower.includes(token)) {
      ids.push(m.anonId);
    }
  }
  return ids;
}

async function enterGroupRoom(room, createdByMe = false) {
  cancelSearch();
  resetRitualsMemory();
  activeRoom = room;
  activeMessages = [];
  isStrangerTyping = false;
  chatSeconds = 0;

  mqtt.subscribe(groupRoomTopic(room.id));
  startGroupHeartbeatAndFailoverLoop();

  if (room.initialAmbientSound && AMBIENT_SOUNDS[room.initialAmbientSound] && room.initialAmbientSound !== "NONE") {
    activeAmbientSound = room.initialAmbientSound;
    ambientAudio.update(activeAmbientSound, isAmbientMutedLocally, false);
    syncAmbientControls();
  }
  if (room.initialSharedMusic?.track) {
    handleIncomingMusicSync({
      action: "CUE",
      track: room.initialSharedMusic.track,
      isPlaying: room.initialSharedMusic.isPlaying,
      positionSec: room.initialSharedMusic.positionSec,
      updatedAtMs: room.initialSharedMusic.updatedAtMs,
    });
  }

  prefs.totalChats += 1;
  savePrefs();
  await vault.ensureSession(room);
  await refreshVaultCounts();
  syncLobbyControls();

  document.getElementById("chatPeerTitle").textContent = room.title;
  document.getElementById("roomCodeBadge").textContent = `#${room.reconnectCode}`;
  document.getElementById("groupMembersBtn").classList.remove("hidden");
  document.getElementById("nextStrangerBtn").textContent = "Switch";
  document.getElementById("messageInput").value = "";
  document.getElementById("messageInput").placeholder = `Message as ${myGroupAlias()}… (@ to mention)`;
  document.getElementById("piiWarningBox").classList.add("hidden");
  clearReplyTarget();
  hideMentionSuggestions();

  appendSystemGroupNote(
    createdByMe
      ? `Circle #${room.reconnectCode} is live (max ${room.maxMembers}). Tap #${room.reconnectCode} or the members pill to invite people.`
      : `Joined "${room.title}" as ${myGroupAlias()}. Tap @ to mention anyone.`
  );

  if (!createdByMe) {
    await publishRoomEncrypted({
      type: "GROUP_MEMBER_JOIN",
      senderId: prefs.anonId,
      alias: myGroupAlias(),
      colorIndex: myGroupColorIndex(),
      joinedAtMs: room.members.get(prefs.anonId)?.joinedAtMs || Date.now(),
      ts: Date.now(),
    });
  }

  if (Array.isArray(room.initialVoiceStates)) {
    for (const vs of room.initialVoiceStates) {
      if (vs?.anonId && vs.anonId !== prefs.anonId) {
        applyRemoteVoiceParticipantState(String(vs.anonId), {
          inVoice: true,
          alias: vs.alias,
          colorIndex: vs.colorIndex,
          role: vs.role,
          micMode: vs.micMode,
          pitchPreset: vs.pitchPreset,
          mutedByHost: vs.mutedByHost,
          speaking: false,
        });
      }
    }
  }

  renderCircleVoiceBar();
  renderMiniGameBanner();
  renderChatMessages();
  updateChatHeaderStatus();
  switchView("viewChat");
  startChatClock();

  triggerBrowserNotification({
    title: createdByMe ? `Created "${room.title}"` : `Joined "${room.title}"`,
    body: `Circle #${room.reconnectCode} · ${room.members.size}/${room.maxMembers} online`,
    tag: "talkstrangers-match",
    isMatch: true,
  });
}

function handleInbox(payloadStr) {
  let data;
  try {
    data = JSON.parse(payloadStr);
  } catch {
    return;
  }
  if (data?.type === "GROUP_JOIN_REQ") {
    handleGroupJoinRequestAsHost(data);
    return;
  }
  if (data?.type === "GROUP_JOIN_ACCEPT") {
    if (!pendingGroupJoin || activeRoom) return;
    if (data.reqId !== pendingGroupJoin.reqId || !data.roomId || !data.roomKey) return;
    const room = buildNewGroupRoomObject({
      roomId: String(data.roomId),
      groupCode: String(data.groupCode || pendingGroupJoin.groupCode || randomReturnCode()),
      title: String(data.title || "Midnight Circle"),
      isPublic: data.isPublic !== false,
      maxMembers: Number(data.maxMembers || 8),
      topic: String(data.topic || prefs.topic),
      region: String(data.region || prefs.region),
      language: String(data.language || prefs.language),
      hostId: String(data.hostId || pendingGroupJoin.hostId || ""),
      roomKey: String(data.roomKey),
      initialMembers: Array.isArray(data.members) ? data.members : [],
      bannedIds: Array.isArray(data.bannedIds) ? data.bannedIds : [],
      activeGame: String(data.activeGame || "NONE"),
      gamePromptIndex: Number(data.gamePromptIndex || 0),
      initialAmbientSound: String(data.activeAmbientSound || "NONE"),
      initialSharedMusic: data.sharedMusic || null,
    });
    if (Array.isArray(data.voiceStates)) {
      room.initialVoiceStates = data.voiceStates;
    }
    enterGroupRoom(room, false);
    return;
  }
  if (data?.type === "VOICE_RTC_SIGNAL") {
    if (!activeRoom?.isGroup || !groupVoice.inVoice) return;
    if (data.roomId !== activeRoom.id || !data.fromId || !data.envelope) return;
    decryptRoomPacket(activeRoom.roomKey, String(data.envelope)).then((dec) => {
      if (dec && dec.roomId === activeRoom?.id && dec.fromId === data.fromId && dec.signal) {
        groupVoiceEngine.handleIncomingRtcSignal(String(data.fromId), dec.signal);
      }
    });
    return;
  }
  if (data?.type === "GROUP_JOIN_REJECT") {
    if (!pendingGroupJoin || activeRoom) return;
    if (data.reqId !== pendingGroupJoin.reqId) return;
    const fallback = pendingGroupJoin.fallbackCreateOnFail;
    const reason = String(data.reason || "");
    if (data.roomId) {
      publicGroupsDirectory.delete(String(data.roomId));
      updateNavGroupsBadge();
    }
    cancelSearch();
    if (fallback) {
      createAndEnterGroupRoom({
        title: DEFAULT_GROUP_TITLES[Math.floor(Math.random() * DEFAULT_GROUP_TITLES.length)],
        isPublic: true,
        maxMembers: 8,
        topic: prefs.topic,
      });
    } else {
      showToast(
        reason === "FULL"
          ? "That circle is currently full"
          : "Unable to join this circle"
      );
      switchView("viewGroups");
    }
    return;
  }
  if (data?.type === "MATCH_OFFER") {
    if (!activeTicketId || activeRoom) return;
    if (data.toTicketId !== activeTicketId || !data.fromId || !data.roomId || !data.roomKey) return;
    if (prefs.blockedIds.includes(data.fromId)) return;

    const room = {
      id: data.roomId,
      isGroup: false,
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
  resetRitualsMemory();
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

  document.getElementById("chatPeerTitle").textContent = "Stranger";
  document.getElementById("roomCodeBadge").textContent = `#${room.reconnectCode}`;
  document.getElementById("groupMembersBtn").classList.add("hidden");
  document.getElementById("nextStrangerBtn").textContent = "Next";
  document.getElementById("messageInput").value = "";
  document.getElementById("messageInput").placeholder = "Message…";
  document.getElementById("piiWarningBox").classList.add("hidden");
  clearReplyTarget();
  hideMentionSuggestions();
  renderCircleVoiceBar();
  renderMiniGameBanner();
  renderChatMessages();
  updateChatHeaderStatus();
  switchView("viewChat");
  startChatClock();

  triggerBrowserNotification({
    title: "Connected with a stranger",
    body: `Room #${room.reconnectCode} is live. Say hi!`,
    tag: "talkstrangers-match",
    isMatch: true,
  });
}

async function handleDecryptedRoomPacket(pkt) {
  if (!activeRoom || !pkt || pkt.senderId === prefs.anonId) return;
  const senderId = String(pkt.senderId || "");

  if (activeRoom.isGroup) {
    if (activeRoom.bannedIds.has(senderId) || prefs.blockedIds.includes(senderId)) return;

    if (pkt.type === "GROUP_MEMBER_JOIN") {
      const now = Date.now();
      const alias = sanitizeNickname(pkt.alias) || autoAliasForAnonId(senderId);
      const isNew = !activeRoom.members.has(senderId);
      activeRoom.members.set(senderId, {
        anonId: senderId,
        alias,
        colorIndex: colorIndexForAnonId(senderId),
        joinedAtMs: Number(pkt.joinedAtMs || now),
        lastHeartbeatMs: now,
        isHost: senderId === activeRoom.hostId,
      });
      activeRoom.peakMembers = Math.max(Number(activeRoom.peakMembers || 1), activeRoom.members.size);
      if (isNew) {
        appendSystemGroupNote(`${alias} joined the circle`);
      }
      if (activeRoom.hostId === prefs.anonId) broadcastPublicGroupBeacon();
      updateChatHeaderStatus();
      if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
        renderGroupMembersModal();
      }
      return;
    }

    if (pkt.type === "GROUP_HEARTBEAT") {
      const now = Date.now();
      const existing = activeRoom.members.get(senderId);
      const alias = sanitizeNickname(pkt.alias) || (existing ? existing.alias : autoAliasForAnonId(senderId));
      activeRoom.members.set(senderId, {
        anonId: senderId,
        alias,
        colorIndex: colorIndexForAnonId(senderId),
        joinedAtMs: Number(pkt.joinedAtMs || existing?.joinedAtMs || now),
        lastHeartbeatMs: now,
        isHost: senderId === activeRoom.hostId,
      });
      activeRoom.peakMembers = Math.max(Number(activeRoom.peakMembers || 1), activeRoom.members.size);
      if (pkt.listeningMusic) {
        groupMusicListeners.add(senderId);
      } else {
        groupMusicListeners.delete(senderId);
      }
      if (pkt.voice && typeof pkt.voice === "object") {
        applyRemoteVoiceParticipantState(senderId, {
          ...pkt.voice,
          alias,
          colorIndex: colorIndexForAnonId(senderId),
        });
      }
      if (!existing) {
        updateChatHeaderStatus();
      }
      return;
    }

    if (pkt.type === "VOICE_STATE") {
      applyRemoteVoiceParticipantState(senderId, pkt);
      return;
    }

    if (pkt.type === "VOICE_MOD") {
      handleIncomingVoiceMod(senderId, pkt);
      return;
    }

    if (pkt.type === "GROUP_LEAVE") {
      const leaving = activeRoom.members.get(senderId);
      const alias = sanitizeNickname(pkt.alias) || leaving?.alias || autoAliasForAnonId(senderId);
      activeRoom.members.delete(senderId);
      groupTypingPeers.delete(senderId);
      groupMusicListeners.delete(senderId);
      if (groupVoice.participants.delete(senderId)) {
        groupVoiceEngine.removePeer(senderId);
      }
      appendSystemGroupNote(`${alias} left the circle`);
      checkGroupRosterAndHostFailover();
      if (activeRoom?.hostId === prefs.anonId) broadcastPublicGroupBeacon();
      updateChatHeaderStatus();
      renderCircleVoiceBar();
      renderGroupVoiceModalIfOpen();
      if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
        renderGroupMembersModal();
      }
      return;
    }

    if (pkt.type === "GROUP_SEEN") {
      const seenTs = Number(pkt.seenUpToTs || 0);
      if (seenTs > 0 && senderId) {
        const prev = groupSeenByPeer.get(senderId);
        if (!prev || seenTs >= prev.seenUpToTs) {
          groupSeenByPeer.set(senderId, {
            alias: resolveGroupSenderAlias(senderId, pkt.senderAlias),
            seenUpToTs: seenTs,
            seenAt: Number(pkt.seenAt || Date.now()),
          });
          renderChatMessages();
        }
      }
      return;
    }

    if (pkt.type === "GROUP_MOD_KICK") {
      if (senderId !== activeRoom.hostId) return;
      const targetId = String(pkt.targetId || "");
      const targetAlias = resolveGroupSenderAlias(targetId, pkt.targetAlias);
      if (targetId === prefs.anonId) {
        showToast("You were removed from this circle by the host");
        finishSession(false);
        return;
      }
      activeRoom.bannedIds.add(targetId);
      activeRoom.members.delete(targetId);
      groupTypingPeers.delete(targetId);
      groupMusicListeners.delete(targetId);
      if (groupVoice.participants.delete(targetId)) {
        groupVoiceEngine.removePeer(targetId);
      }
      appendSystemGroupNote(`${targetAlias} was removed by host`);
      updateChatHeaderStatus();
      renderCircleVoiceBar();
      renderGroupVoiceModalIfOpen();
      if (!document.getElementById("groupMembersModal")?.classList.contains("hidden")) {
        renderGroupMembersModal();
      }
      return;
    }

    if (pkt.type === "GROUP_VOTE_KICK") {
      const targetId = String(pkt.targetId || "");
      if (targetId) {
        applyGroupVoteKick(senderId, targetId, String(pkt.targetAlias || ""));
      }
      return;
    }
  }

  if (pkt.type === "MSG") {
    if (activeRoom.isGroup && activeRoom.mutedPeerIds.has(senderId)) return;
    if (activeRoom.isGroup && senderId && !activeRoom.members.has(senderId)) {
      activeRoom.members.set(senderId, {
        anonId: senderId,
        alias: sanitizeNickname(pkt.senderAlias) || autoAliasForAnonId(senderId),
        colorIndex: colorIndexForAnonId(senderId),
        joinedAtMs: Date.now(),
        lastHeartbeatMs: Date.now(),
        isHost: senderId === activeRoom.hostId,
      });
    }
    let replyTo = null;
    if (pkt.replyTo && typeof pkt.replyTo === "object" && pkt.replyTo.text) {
      replyTo = {
        id: String(pkt.replyTo.id || ""),
        text: String(pkt.replyTo.text || "").slice(0, 180),
        senderId: String(pkt.replyTo.senderId || ""),
        senderAlias: String(pkt.replyTo.senderAlias || ""),
      };
    }
    const senderAlias = activeRoom.isGroup
      ? resolveGroupSenderAlias(senderId, pkt.senderAlias)
      : "Stranger";
    const mentions = Array.isArray(pkt.mentions) ? pkt.mentions.map(String) : [];
    const msg = {
      id: pkt.id || `msg_${Date.now()}_${randomHex(6)}`,
      roomId: activeRoom.id,
      senderId,
      senderAlias,
      senderColorIndex: Number.isFinite(pkt.senderColorIndex)
        ? Number(pkt.senderColorIndex)
        : colorIndexForAnonId(senderId),
      mentions,
      isMine: false,
      text: String(pkt.text || ""),
      kind: pkt.kind || "TEXT",
      ts: Number(pkt.ts || Date.now()),
      replyTo,
    };
    if (!msg.text) return;
    if (!activeMessages.some((m) => m.id === msg.id)) {
      activeMessages.push(msg);
      activeMessages.sort((a, b) => (a.ts || 0) - (b.ts || 0));
      isStrangerTyping = false;
      if (activeRoom.isGroup) {
        groupTypingPeers.delete(senderId);
      }
      if (msg.kind === "NAPKIN_SKETCH") {
        sketchStrokes = [];
        peerSketchCursor = null;
        renderLiveNapkinCanvas();
      }
      renderChatMessages();
      updateChatHeaderStatus();
      await vault.saveMessage(activeRoom, msg, activeMessages.filter((m) => m.kind !== "SYSTEM").length, chatSeconds);
      refreshVaultCounts();

      const mentionedMe =
        mentions.includes(prefs.anonId) ||
        (activeRoom.isGroup && msg.text.toLowerCase().includes(`@${myGroupAlias().toLowerCase()}`));
      const repliedToMe = Boolean(replyTo && replyTo.senderId === prefs.anonId);

      let notifTitle = "Stranger";
      if (activeRoom.isGroup) {
        if (mentionedMe) notifTitle = `${senderAlias} mentioned you in ${activeRoom.title}`;
        else if (repliedToMe) notifTitle = `${senderAlias} replied to you`;
        else notifTitle = `${senderAlias} · ${activeRoom.title}`;
      } else if (repliedToMe) {
        notifTitle = "Stranger replied to you";
      }

      triggerBrowserNotification({
        title: notifTitle,
        body: humanPreviewFor(msg.kind, msg.text),
        tag: mentionedMe || repliedToMe ? `talkstrangers-mention-${msg.id}` : "talkstrangers-chat",
        isMatch: mentionedMe,
      });

      emitSeenForLatestIncomingIfVisible();
    }
  } else if (pkt.type === "MSG_SEEN") {
    const incomingSeenTs = Number(pkt.seenUpToTs || 0);
    const incomingMsgId = String(pkt.messageId || "");
    if (incomingSeenTs > 0 || incomingMsgId) {
      if (incomingSeenTs >= peerLastSeenTs) {
        peerLastSeenTs = incomingSeenTs;
      }
      if (incomingMsgId) {
        peerLastSeenMsgId = incomingMsgId;
      }
      peerSeenAtMs = Number(pkt.seenAt || Date.now());
      renderChatMessages();
    }
  } else if (pkt.type === "TYPING") {
    if (activeRoom.isGroup) {
      if (activeRoom.mutedPeerIds.has(senderId)) return;
      if (pkt.typing) {
        groupTypingPeers.set(senderId, {
          alias: resolveGroupSenderAlias(senderId, pkt.senderAlias),
          expiresAt: Date.now() + 4200,
        });
      } else {
        groupTypingPeers.delete(senderId);
      }
    } else {
      isStrangerTyping = Boolean(pkt.typing);
    }
    updateChatHeaderStatus();
    renderChatMessages();
  } else if (pkt.type === "GAME") {
    activeRoom.activeGame = pkt.game || "NONE";
    activeRoom.gamePromptIndex = Number(pkt.promptIndex || 0);
    renderMiniGameBanner();
    if (activeRoom.isGroup && activeRoom.hostId === prefs.anonId) broadcastPublicGroupBeacon();
  } else if (pkt.type === "BLIND_COMMIT") {
    const cardId = String(pkt.cardId || "");
    const sealed = String(pkt.sealed || "");
    if (!cardId || !sealed) return;
    let entry = activeBlindCards.find((c) => c.cardId === cardId);
    if (!entry) {
      entry = {
        cardId,
        prompt: String(pkt.prompt || "Blind question"),
        initiatedByMe: false,
        ts: Number(pkt.ts || Date.now()),
        myAnswerPlain: null,
        mySealed: null,
        myRevealKey: null,
        peerSealed: sealed,
        peerRevealKey: null,
        peerAnswerPlain: null,
        archived: false,
      };
      activeBlindCards.push(entry);
    } else {
      if (!entry.prompt && pkt.prompt) entry.prompt = String(pkt.prompt);
      entry.peerSealed = sealed;
    }
    await reconcileBlindCard(cardId);
  } else if (pkt.type === "BLIND_REVEAL") {
    const cardId = String(pkt.cardId || "");
    const revealKey = String(pkt.revealKey || "");
    if (!cardId || !revealKey) return;
    let entry = activeBlindCards.find((c) => c.cardId === cardId);
    if (!entry) {
      entry = {
        cardId,
        prompt: "",
        initiatedByMe: false,
        ts: Date.now(),
        myAnswerPlain: null,
        mySealed: null,
        myRevealKey: null,
        peerSealed: null,
        peerRevealKey: revealKey,
        peerAnswerPlain: null,
        archived: false,
      };
      activeBlindCards.push(entry);
    } else {
      entry.peerRevealKey = revealKey;
    }
    await reconcileBlindCard(cardId);
  } else if (pkt.type === "CAPSULE_OFFER") {
    const capsuleId = String(pkt.capsuleId || "");
    const sealed = String(pkt.sealed || "");
    if (!capsuleId || !sealed) return;
    let cap = activeTrustCapsules.find((c) => c.capsuleId === capsuleId);
    if (!cap) {
      cap = {
        capsuleId,
        label: String(pkt.label || "Midnight keepsake"),
        initiatedByMe: false,
        ts: Number(pkt.ts || Date.now()),
        myNotePlain: null,
        mySealed: null,
        myRevealKey: null,
        peerSealed: sealed,
        peerRevealKey: null,
        peerNotePlain: null,
        archived: false,
      };
      activeTrustCapsules.push(cap);
    } else {
      if (!cap.label && pkt.label) cap.label = String(pkt.label);
      cap.peerSealed = sealed;
    }
    await reconcileTrustCapsule(capsuleId);
  } else if (pkt.type === "CAPSULE_UNLOCK") {
    const capsuleId = String(pkt.capsuleId || "");
    const sealed = String(pkt.sealed || "");
    if (!capsuleId || !sealed) return;
    let cap = activeTrustCapsules.find((c) => c.capsuleId === capsuleId);
    if (!cap) {
      cap = {
        capsuleId,
        label: "Midnight keepsake",
        initiatedByMe: false,
        ts: Date.now(),
        myNotePlain: null,
        mySealed: null,
        myRevealKey: null,
        peerSealed: sealed,
        peerRevealKey: null,
        peerNotePlain: null,
        archived: false,
      };
      activeTrustCapsules.push(cap);
    } else {
      cap.peerSealed = sealed;
    }
    await reconcileTrustCapsule(capsuleId);
  } else if (pkt.type === "CAPSULE_OPEN") {
    const capsuleId = String(pkt.capsuleId || "");
    const revealKey = String(pkt.revealKey || "");
    if (!capsuleId || !revealKey) return;
    const cap = activeTrustCapsules.find((c) => c.capsuleId === capsuleId);
    if (cap) {
      cap.peerRevealKey = revealKey;
      await reconcileTrustCapsule(capsuleId);
    }
  } else if (pkt.type === "SKETCH_OPEN") {
    peerSketchOpen = pkt.open !== false;
    syncSketchIndicators();
    const sheetOpen = !document.getElementById("sketchpadModal").classList.contains("hidden");
    if (peerSketchOpen && !sheetOpen) {
      const who = activeRoom.isGroup ? resolveGroupSenderAlias(senderId) : "Stranger";
      showToast(`${who} opened the napkin sketchpad — tap + to draw together`);
    }
  } else if (pkt.type === "SKETCH_STROKE") {
    const strokeId = String(pkt.strokeId || "");
    const pts = Array.isArray(pkt.pts)
      ? pkt.pts.slice(0, 600).map((n) => Math.max(0, Math.min(1000, Math.round(Number(n) || 0))))
      : [];
    if (!strokeId || pts.length < 2) return;
    peerSketchOpen = true;
    const stroke = {
      id: strokeId,
      authorId: pkt.senderId,
      color: pkt.color || "INK",
      width: pkt.width || "FINE",
      points: pts,
    };
    const idx = sketchStrokes.findIndex((s) => s.id === strokeId);
    if (idx >= 0) sketchStrokes[idx] = stroke;
    else sketchStrokes.push(stroke);

    if (pkt.done) {
      peerSketchCursor = null;
    } else {
      peerSketchCursor = {
        x: pts[pts.length - 2],
        y: pts[pts.length - 1],
        color: stroke.color,
      };
    }
    syncSketchIndicators();
    renderLiveNapkinCanvas();
  } else if (pkt.type === "SKETCH_CLEAR") {
    sketchStrokes = [];
    peerSketchCursor = null;
    renderLiveNapkinCanvas();
  } else if (pkt.type === "AMBIENT_SYNC") {
    const sound = AMBIENT_SOUNDS[pkt.sound] ? pkt.sound : "NONE";
    activeAmbientSound = sound;
    const running = ambientAudio.update(sound, isAmbientMutedLocally, isSharedMusicAudible());
    syncAmbientControls();
    updateChatHeaderStatus();
    const who = activeRoom.isGroup ? resolveGroupSenderAlias(senderId) : "Stranger";
    if (sound === "NONE") {
      showToast(`${who} turned off the room soundscape`);
    } else if (!running && !isAmbientMutedLocally) {
      showToast(`${who} tuned to ${AMBIENT_SOUNDS[sound].title} — tap sound icon to listen`);
    } else {
      showToast(`${who} tuned the room to ${AMBIENT_SOUNDS[sound].title}`);
    }
  } else if (pkt.type === "MUSIC_SYNC") {
    if (activeRoom.isGroup && senderId) {
      if (String(pkt.action || "").toUpperCase() === "STOP") {
        groupMusicListeners.clear();
      } else {
        groupMusicListeners.add(senderId);
      }
    }
    handleIncomingMusicSync(pkt);
  } else if (pkt.type === "MUSIC_JOIN") {
    const joined = pkt.joined !== false;
    if (activeRoom.isGroup) {
      if (joined) groupMusicListeners.add(senderId);
      else groupMusicListeners.delete(senderId);
      sharedMusic.peerListening = groupMusicListeners.size > 0;
    } else {
      sharedMusic.peerListening = joined;
    }
    renderNowPlayingBar();
    syncMusicTrayIndicators();
    if (joined && sharedMusic.activeTrack) {
      const who = activeRoom.isGroup ? resolveGroupSenderAlias(senderId) : "Stranger";
      showToast(`${who} tuned in — listening together`);
    }
  } else if (pkt.type === "LEAVE" && !activeRoom.isGroup) {
    finishSession(false);
  }
}

// --- Commit-Reveal Reconciliation & Vault Persistence ---

async function reconcileBlindCard(cardId) {
  if (!activeRoom) return;
  const card = activeBlindCards.find((c) => c.cardId === cardId);
  if (!card) return;

  if (card.mySealed && card.peerSealed && card.myRevealKey && !sentBlindReveals.has(cardId)) {
    sentBlindReveals.add(cardId);
    await publishRoomEncrypted({
      type: "BLIND_REVEAL",
      senderId: prefs.anonId,
      cardId,
      revealKey: card.myRevealKey,
    });
  }

  if (!card.peerAnswerPlain && card.peerSealed && card.peerRevealKey) {
    const dec = await decryptRoomPacket(card.peerRevealKey, card.peerSealed);
    if (dec?.answer) {
      card.peerAnswerPlain = String(dec.answer);
    }
  }

  const isRevealed = Boolean(card.myAnswerPlain && card.peerAnswerPlain);
  if (isRevealed && !card.archived) {
    card.archived = true;
    const payloadStr = JSON.stringify({
      cardId: card.cardId,
      prompt: card.prompt,
      mine: card.myAnswerPlain,
      theirs: card.peerAnswerPlain,
    });
    const revealedMsg = {
      id: card.cardId,
      roomId: activeRoom.id,
      senderId: prefs.anonId,
      isMine: Boolean(card.initiatedByMe),
      text: payloadStr,
      kind: "BLIND_CARD",
      ts: card.ts,
    };
    if (!activeMessages.some((m) => m.id === revealedMsg.id)) {
      activeMessages.push(revealedMsg);
      activeMessages.sort((a, b) => (a.ts || 0) - (b.ts || 0));
      await vault.saveMessage(activeRoom, revealedMsg, activeMessages.length, chatSeconds);
      refreshVaultCounts();
    }
  }

  renderChatMessages();
}

async function reconcileTrustCapsule(capsuleId) {
  if (!activeRoom) return;
  const cap = activeTrustCapsules.find((c) => c.capsuleId === capsuleId);
  if (!cap) return;

  if (cap.mySealed && cap.peerSealed && cap.myRevealKey && !sentCapsuleOpens.has(capsuleId)) {
    sentCapsuleOpens.add(capsuleId);
    await publishRoomEncrypted({
      type: "CAPSULE_OPEN",
      senderId: prefs.anonId,
      capsuleId,
      revealKey: cap.myRevealKey,
    });
  }

  if (!cap.peerNotePlain && cap.peerSealed && cap.peerRevealKey) {
    const dec = await decryptRoomPacket(cap.peerRevealKey, cap.peerSealed);
    if (dec?.note) {
      cap.peerNotePlain = String(dec.note);
    }
  }

  const isUnlocked = Boolean(cap.myNotePlain && cap.peerNotePlain);
  if (isUnlocked && !cap.archived) {
    cap.archived = true;
    const payloadStr = JSON.stringify({
      capsuleId: cap.capsuleId,
      label: cap.label,
      mine: cap.myNotePlain,
      theirs: cap.peerNotePlain,
    });
    const unlockedMsg = {
      id: cap.capsuleId,
      roomId: activeRoom.id,
      senderId: prefs.anonId,
      isMine: Boolean(cap.initiatedByMe),
      text: payloadStr,
      kind: "TRUST_CAPSULE",
      ts: cap.ts,
    };
    if (!activeMessages.some((m) => m.id === unlockedMsg.id)) {
      activeMessages.push(unlockedMsg);
      activeMessages.sort((a, b) => (a.ts || 0) - (b.ts || 0));
      showToast("Mutual Trust Capsule unlocked & saved");
      await vault.saveMessage(activeRoom, unlockedMsg, activeMessages.length, chatSeconds);
      refreshVaultCounts();
    }
  }

  renderChatMessages();
}

// --- Shared Ritual User Actions ---

function openBlindCardSheet(targetCardId = null) {
  document.getElementById("icebreakerModal").classList.add("hidden");
  respondingBlindCardId = targetCardId;
  const existing = targetCardId ? activeBlindCards.find((c) => c.cardId === targetCardId) : null;

  document.getElementById("blindCardModalTitle").textContent = existing
    ? "Reveal Blind Card"
    : "Blind Simultaneous Card";
  document.getElementById("submitBlindCardBtn").textContent = existing
    ? "Seal & reveal both answers"
    : "Seal & send blind card";

  const composeGroup = document.getElementById("blindPromptComposeGroup");
  const readonlyBox = document.getElementById("blindPromptReadonlyBox");
  const promptInput = document.getElementById("blindPromptInput");
  const answerInput = document.getElementById("blindAnswerInput");

  answerInput.value = "";
  if (existing) {
    composeGroup.classList.add("hidden");
    readonlyBox.classList.remove("hidden");
    readonlyBox.textContent = existing.prompt;
  } else {
    composeGroup.classList.remove("hidden");
    readonlyBox.classList.add("hidden");
    promptInput.value = BLIND_CARD_PROMPTS[blindPromptCursor % BLIND_CARD_PROMPTS.length];
  }

  document.getElementById("blindCardModal").classList.remove("hidden");
  answerInput.focus();
}

async function submitBlindCard() {
  if (!activeRoom) return;
  const existing = respondingBlindCardId
    ? activeBlindCards.find((c) => c.cardId === respondingBlindCardId)
    : null;
  const promptText = (existing ? existing.prompt : document.getElementById("blindPromptInput").value)
    .trim()
    .slice(0, 240);
  const answerText = document.getElementById("blindAnswerInput").value.trim().slice(0, 500);

  if (!promptText || !answerText) {
    showToast("Write both a question and your secret answer");
    return;
  }

  const cardId = existing ? existing.cardId : `bc_${Date.now()}_${randomHex(6)}`;
  const ts = existing ? existing.ts : Date.now();
  const oneTimeKey = generateRoomKeyBase64();
  const sealed = await encryptRoomPacket(oneTimeKey, { answer: answerText });

  const sent = await publishRoomEncrypted({
    type: "BLIND_COMMIT",
    senderId: prefs.anonId,
    cardId,
    prompt: promptText,
    sealed,
    ts,
  });

  if (!sent) {
    showToast("Reconnecting to live relay… try again");
    return;
  }

  if (!existing) {
    activeBlindCards.push({
      cardId,
      prompt: promptText,
      initiatedByMe: true,
      ts,
      myAnswerPlain: answerText,
      mySealed: sealed,
      myRevealKey: oneTimeKey,
      peerSealed: null,
      peerRevealKey: null,
      peerAnswerPlain: null,
      archived: false,
    });
  } else {
    existing.myAnswerPlain = answerText;
    existing.mySealed = sealed;
    existing.myRevealKey = oneTimeKey;
  }

  document.getElementById("blindCardModal").classList.add("hidden");
  respondingBlindCardId = null;
  await reconcileBlindCard(cardId);
}

function openTrustCapsuleModal(targetCapsuleId = null) {
  document.getElementById("icebreakerModal").classList.add("hidden");
  unlockingCapsuleId = targetCapsuleId;
  const existing = targetCapsuleId ? activeTrustCapsules.find((c) => c.capsuleId === targetCapsuleId) : null;

  document.getElementById("trustCapsuleModalTitle").textContent = existing
    ? "Unlock Trust Capsule"
    : "Mutual Trust Capsule";
  document.getElementById("trustCapsuleModalDesc").textContent = existing
    ? `Unlock "${existing.label}" together. Add a reciprocal keepsake or leave blank.`
    : "Seal a song, social handle, or parting note. Your decryption key stays in your browser until both of you choose to unlock.";
  document.getElementById("capsuleLabelGroup").classList.toggle("hidden", Boolean(existing));
  document.getElementById("capsuleNoteLabel").textContent = existing
    ? "Reciprocal keepsake (optional)"
    : "Sealed keepsake note";
  document.getElementById("capsuleNoteInput").placeholder = existing
    ? "Add your handle, song, or parting note (optional)…"
    : "e.g. Listen to 'Tomake Chai' tonight — or @handle";
  document.getElementById("capsuleNoteInput").value = "";
  document.getElementById("submitTrustCapsuleBtn").textContent = existing
    ? "Confirm mutual unlock"
    : "Seal & drop capsule";

  document.getElementById("trustCapsuleModal").classList.remove("hidden");
  document.getElementById("capsuleNoteInput").focus();
}

async function submitTrustCapsule() {
  if (!activeRoom) return;
  const existing = unlockingCapsuleId
    ? activeTrustCapsules.find((c) => c.capsuleId === unlockingCapsuleId)
    : null;
  const rawNote = document.getElementById("capsuleNoteInput").value.trim().slice(0, 500);
  const cleanNote = existing ? rawNote || "Unlocked together" : rawNote;

  if (!cleanNote) {
    showToast("Write a keepsake note to seal inside the capsule");
    return;
  }

  const capsuleId = existing ? existing.capsuleId : `cap_${Date.now()}_${randomHex(6)}`;
  const label = (existing ? existing.label : document.getElementById("capsuleLabelInput").value)
    .trim()
    .slice(0, 80) || "Midnight keepsake";
  const ts = existing ? existing.ts : Date.now();
  const oneTimeKey = generateRoomKeyBase64();
  const sealed = await encryptRoomPacket(oneTimeKey, { note: cleanNote });

  const sent = existing
    ? await publishRoomEncrypted({
        type: "CAPSULE_UNLOCK",
        senderId: prefs.anonId,
        capsuleId,
        sealed,
      })
    : await publishRoomEncrypted({
        type: "CAPSULE_OFFER",
        senderId: prefs.anonId,
        capsuleId,
        label,
        sealed,
        ts,
      });

  if (!sent) {
    showToast("Reconnecting to live relay… try again");
    return;
  }

  if (!existing) {
    activeTrustCapsules.push({
      capsuleId,
      label,
      initiatedByMe: true,
      ts,
      myNotePlain: cleanNote,
      mySealed: sealed,
      myRevealKey: oneTimeKey,
      peerSealed: null,
      peerRevealKey: null,
      peerNotePlain: null,
      archived: false,
    });
  } else {
    existing.myNotePlain = cleanNote;
    existing.mySealed = sealed;
    existing.myRevealKey = oneTimeKey;
  }

  document.getElementById("trustCapsuleModal").classList.add("hidden");
  unlockingCapsuleId = null;
  await reconcileTrustCapsule(capsuleId);
}

function openSketchpadModal() {
  document.getElementById("icebreakerModal").classList.add("hidden");
  document.getElementById("sketchpadModal").classList.remove("hidden");
  syncSketchIndicators();
  renderLiveNapkinCanvas();
  publishRoomEncrypted({ type: "SKETCH_OPEN", senderId: prefs.anonId, open: true });
}

function closeSketchpadModal() {
  document.getElementById("sketchpadModal").classList.add("hidden");
  if (activeRoom) {
    publishRoomEncrypted({ type: "SKETCH_OPEN", senderId: prefs.anonId, open: false });
  }
}

function openAmbientModal() {
  document.getElementById("icebreakerModal").classList.add("hidden");
  renderAmbientModal();
  document.getElementById("ambientModal").classList.remove("hidden");
}

async function selectAmbientSound(soundKey) {
  if (!activeRoom) return;
  ambientAudio.unlock();
  activeAmbientSound = soundKey;
  isAmbientMutedLocally = false;
  ambientAudio.update(soundKey, false, isSharedMusicAudible());
  syncAmbientControls();
  updateChatHeaderStatus();
  document.getElementById("ambientModal").classList.add("hidden");

  await publishRoomEncrypted({
    type: "AMBIENT_SYNC",
    senderId: prefs.anonId,
    sound: soundKey,
  });

  showToast(
    soundKey === "NONE"
      ? "Room soundscape turned off"
      : `Synced room to ${AMBIENT_SOUNDS[soundKey].title}`
  );
}

function toggleLocalAmbientMute() {
  ambientAudio.unlock();
  if (activeAmbientSound === "NONE") {
    openAmbientModal();
    return;
  }
  // If browser audio context was suspended on peer sync, first tap resumes without muting
  if (ambientAudio.ctx && ambientAudio.ctx.state !== "running" && !isAmbientMutedLocally) {
    ambientAudio.update(activeAmbientSound, false, isSharedMusicAudible());
    syncAmbientControls();
    updateChatHeaderStatus();
    return;
  }
  isAmbientMutedLocally = !isAmbientMutedLocally;
  ambientAudio.update(activeAmbientSound, isAmbientMutedLocally, isSharedMusicAudible());
  syncAmbientControls();
  updateChatHeaderStatus();
  renderAmbientModal();
}

// --- Shared Listening Room Co-DJ Actions & Sync ---

function estimatedMusicPositionSec(nowMs = Date.now()) {
  const track = sharedMusic.activeTrack;
  if (!track || track.sourceType === "RADIO") return 0;
  if (!sharedMusic.isPlaying || sharedMusic.anchorEpochMs <= 0) {
    return Math.max(0, Number(sharedMusic.anchorPositionSec || 0));
  }
  const delta = Math.max(0, nowMs - sharedMusic.anchorEpochMs) / 1000;
  return Math.max(0, Number(sharedMusic.anchorPositionSec || 0) + delta);
}

function isSharedMusicAudible() {
  return Boolean(
    sharedMusic.activeTrack &&
      sharedMusic.hasJoinedListening &&
      sharedMusic.isPlaying &&
      !sharedMusic.isLocallyMuted
  );
}

function refreshAmbientDucking() {
  if (activeAmbientSound !== "NONE") {
    ambientAudio.update(
      activeAmbientSound,
      isAmbientMutedLocally,
      isSharedMusicAudible() || Boolean(groupVoice.isDuckingApplied)
    );
  }
}

function syncLocalMediaController() {
  if (!sharedMusic.activeTrack || !sharedMusic.hasJoinedListening) {
    musicController.stopAll();
    refreshAmbientDucking();
    return;
  }
  musicController.sync({
    track: sharedMusic.activeTrack,
    isPlaying: sharedMusic.isPlaying,
    targetPositionSec: estimatedMusicPositionSec(),
    muted: sharedMusic.isLocallyMuted,
  });
  refreshAmbientDucking();
}

async function publishMusicSync(action, track, isPlaying, positionSec) {
  if (!activeRoom) return false;
  const payload = {
    type: "MUSIC_SYNC",
    senderId: prefs.anonId,
    action,
    isPlaying: Boolean(isPlaying),
    positionSec: Math.max(0, Number(positionSec || 0)),
    updatedAtMs: Date.now(),
  };
  if (track) {
    payload.track = {
      trackId: track.trackId,
      sourceType: track.sourceType,
      title: track.title,
      artist: track.artist,
      mediaRef: track.mediaRef,
      thumbnailUrl: resolveTrackThumbUrl(track),
    };
  }
  return publishRoomEncrypted(payload);
}

async function cueSharedTrack(rawTrack, emitVaultCard = true) {
  if (!activeRoom || !rawTrack?.mediaRef) return;
  const cleanTrack = {
    trackId: rawTrack.trackId || `trk_${Date.now()}_${randomHex(6)}`,
    sourceType: ["YOUTUBE", "RADIO", "PREVIEW"].includes(rawTrack.sourceType)
      ? rawTrack.sourceType
      : "YOUTUBE",
    title: String(rawTrack.title || "Shared Track").slice(0, 150),
    artist: String(rawTrack.artist || "").slice(0, 110),
    mediaRef: String(rawTrack.mediaRef).trim(),
    thumbnailUrl: resolveTrackThumbUrl(rawTrack),
  };

  const wasJoined = sharedMusic.hasJoinedListening;
  sharedMusic.activeTrack = cleanTrack;
  sharedMusic.isPlaying = true;
  sharedMusic.anchorPositionSec = 0;
  sharedMusic.anchorEpochMs = Date.now();
  sharedMusic.initiatedByMe = true;
  sharedMusic.hasJoinedListening = true;
  sharedMusic.inviteDismissedForTrackId = null;
  sharedMusic.embedErrorCode = null;
  if (cleanTrack.sourceType !== "YOUTUBE") {
    sharedMusic.isExpanded = false;
  }

  document.getElementById("musicDeckModal")?.classList.add("hidden");
  document.getElementById("icebreakerModal")?.classList.add("hidden");

  syncLocalMediaController();
  renderNowPlayingBar();
  syncMusicTrayIndicators();
  syncSketchIndicators();

  await publishMusicSync("CUE", cleanTrack, true, 0);
  if (activeRoom?.isGroup && activeRoom.hostId === prefs.anonId) {
    broadcastPublicGroupBeacon();
  }
  if (!wasJoined) {
    await publishRoomEncrypted({
      type: "MUSIC_JOIN",
      senderId: prefs.anonId,
      joined: true,
    });
  }

  if (emitVaultCard) {
    const encoded = JSON.stringify(cleanTrack);
    await sendChatMessage(encoded, "SHARED_TRACK");
  }
}

async function joinSharedListening() {
  if (!activeRoom || !sharedMusic.activeTrack) return;
  sharedMusic.hasJoinedListening = true;
  sharedMusic.inviteDismissedForTrackId = null;
  sharedMusic.embedErrorCode = null;

  syncLocalMediaController();
  renderNowPlayingBar();
  syncMusicTrayIndicators();
  syncSketchIndicators();

  await publishRoomEncrypted({
    type: "MUSIC_JOIN",
    senderId: prefs.anonId,
    joined: true,
  });
}

function dismissMusicInvite() {
  if (!sharedMusic.activeTrack) return;
  sharedMusic.inviteDismissedForTrackId = sharedMusic.activeTrack.trackId;
  renderNowPlayingBar();
}

async function toggleSharedMusicPlayPause() {
  if (!activeRoom || !sharedMusic.activeTrack) return;
  if (!sharedMusic.hasJoinedListening) {
    await joinSharedListening();
    return;
  }
  const livePos =
    musicController.getCurrentPositionSec() || estimatedMusicPositionSec();
  const nextPlaying = !sharedMusic.isPlaying;
  sharedMusic.isPlaying = nextPlaying;
  sharedMusic.anchorPositionSec = sharedMusic.activeTrack.sourceType === "RADIO" ? 0 : livePos;
  sharedMusic.anchorEpochMs = Date.now();

  syncLocalMediaController();
  renderNowPlayingBar();

  await publishMusicSync(
    nextPlaying ? "PLAY" : "PAUSE",
    sharedMusic.activeTrack,
    nextPlaying,
    sharedMusic.anchorPositionSec
  );
}

async function handleLocalYouTubeStateChange(playing, currentPosSec) {
  if (!activeRoom || !sharedMusic.activeTrack || !sharedMusic.hasJoinedListening) return;
  if (sharedMusic.activeTrack.sourceType !== "YOUTUBE") return;

  const prevPlaying = sharedMusic.isPlaying;
  const expectedPos = estimatedMusicPositionSec();
  const posJump = Math.abs(currentPosSec - expectedPos) > 2.8;
  if (prevPlaying === playing && !posJump) return;

  sharedMusic.isPlaying = playing;
  sharedMusic.anchorPositionSec = Math.max(0, Number(currentPosSec || 0));
  sharedMusic.anchorEpochMs = Date.now();
  refreshAmbientDucking();
  renderNowPlayingBar();

  const action = prevPlaying !== playing ? (playing ? "PLAY" : "PAUSE") : "SEEK";
  await publishMusicSync(action, sharedMusic.activeTrack, playing, sharedMusic.anchorPositionSec);
}

function toggleLocalMusicMute() {
  if (!sharedMusic.activeTrack) return;
  sharedMusic.isLocallyMuted = !sharedMusic.isLocallyMuted;
  syncLocalMediaController();
  renderNowPlayingBar();
}

function toggleMusicVideoExpanded() {
  if (sharedMusic.activeTrack?.sourceType !== "YOUTUBE") return;
  sharedMusic.isExpanded = !sharedMusic.isExpanded;
  renderNowPlayingBar();
}

async function stopSharedMusic(broadcast = true) {
  const hadTrack = Boolean(sharedMusic.activeTrack);
  musicController.stopAll();
  sharedMusic.activeTrack = null;
  sharedMusic.isPlaying = false;
  sharedMusic.anchorPositionSec = 0;
  sharedMusic.anchorEpochMs = 0;
  sharedMusic.isExpanded = false;
  sharedMusic.embedErrorCode = null;
  sharedMusic.inviteDismissedForTrackId = null;
  groupMusicListeners.clear();

  refreshAmbientDucking();
  renderNowPlayingBar();
  syncMusicTrayIndicators();
  syncSketchIndicators();

  if (broadcast && hadTrack && activeRoom) {
    await publishMusicSync("STOP", null, false, 0);
    if (activeRoom.isGroup && activeRoom.hostId === prefs.anonId) {
      broadcastPublicGroupBeacon();
    }
  }
}

function handleIncomingMusicSync(pkt) {
  const action = String(pkt.action || "CUE").toUpperCase();
  if (action === "STOP") {
    stopSharedMusic(false);
    showToast(activeRoom?.isGroup ? "Listening session ended" : "Stranger ended the listening session");
    return;
  }

  let parsedTrack = sharedMusic.activeTrack;
  if (pkt.track && pkt.track.mediaRef && pkt.track.title) {
    const src = ["YOUTUBE", "RADIO", "PREVIEW"].includes(pkt.track.sourceType)
      ? pkt.track.sourceType
      : "YOUTUBE";
    parsedTrack = {
      trackId: String(pkt.track.trackId || `trk_${Date.now()}`),
      sourceType: src,
      title: String(pkt.track.title).slice(0, 150),
      artist: String(pkt.track.artist || "").slice(0, 110),
      mediaRef: String(pkt.track.mediaRef).trim(),
      thumbnailUrl: String(pkt.track.thumbnailUrl || ""),
    };
    parsedTrack.thumbnailUrl = resolveTrackThumbUrl(parsedTrack);
  }
  if (!parsedTrack) return;

  const isNewTrack = sharedMusic.activeTrack?.trackId !== parsedTrack.trackId;
  const senderUpdatedMs = Number(pkt.updatedAtMs || 0);
  const now = Date.now();
  // Compensate only reasonable network transit (0..4s) to avoid device clock skew jumps
  const transitSec =
    senderUpdatedMs > 0 && now >= senderUpdatedMs && now - senderUpdatedMs <= 4000
      ? (now - senderUpdatedMs) / 1000
      : 0;
  const basePos = Math.max(0, Number(pkt.positionSec || 0));
  const syncedPos =
    parsedTrack.sourceType === "RADIO"
      ? 0
      : pkt.isPlaying
      ? basePos + transitSec
      : basePos;

  sharedMusic.activeTrack = parsedTrack;
  sharedMusic.isPlaying = Boolean(pkt.isPlaying);
  sharedMusic.anchorPositionSec = syncedPos;
  sharedMusic.anchorEpochMs = now;
  sharedMusic.peerListening = true;
  if (isNewTrack) {
    sharedMusic.initiatedByMe = false;
    sharedMusic.embedErrorCode = null;
    sharedMusic.inviteDismissedForTrackId = null;
    if (parsedTrack.sourceType !== "YOUTUBE") {
      sharedMusic.isExpanded = false;
    }
  }

  if (sharedMusic.hasJoinedListening) {
    syncLocalMediaController();
  }
  renderNowPlayingBar();
  syncMusicTrayIndicators();
  syncSketchIndicators();
}

function openMusicDeckModal(initialTab = null) {
  document.getElementById("icebreakerModal")?.classList.add("hidden");
  if (initialTab) activeMusicDeckTab = initialTab;
  setMusicSearchError(null);
  renderMusicDeckModal();
  document.getElementById("musicDeckModal")?.classList.remove("hidden");
}

function setMusicSearchError(msg) {
  const box = document.getElementById("musicSearchErrorBox");
  if (!box) return;
  if (!msg) {
    box.classList.add("hidden");
    box.textContent = "";
  } else {
    box.textContent = msg;
    box.classList.remove("hidden");
  }
}

async function sendChatMessage(overrideText = null, kind = "TEXT") {
  if (!activeRoom) return;
  notifSounds.unlock();
  const input = document.getElementById("messageInput");
  const text = (overrideText !== null ? overrideText : input.value).trim();
  if (!text) return;

  // Attach active reply quote when sending typed text or reaction
  const attachedReply =
    activeReplyTarget && (overrideText === null || kind === "REACTION")
      ? {
          id: activeReplyTarget.id,
          text: activeReplyTarget.text,
          senderId: activeReplyTarget.senderId,
          senderAlias: activeReplyTarget.senderAlias || "",
        }
      : null;

  const mentions = activeRoom.isGroup && kind === "TEXT" ? extractMentionIdsFromText(text) : [];

  if (overrideText === null) {
    input.value = "";
    document.getElementById("piiWarningBox").classList.add("hidden");
    hideMentionSuggestions();
  }
  if (attachedReply) {
    clearReplyTarget();
  }
  lastTypingSent = false;
  clearTimeout(typingTimeout);

  const myAlias = activeRoom.isGroup ? myGroupAlias() : "You";
  const myColor = myGroupColorIndex();

  const msg = {
    id: `msg_${Date.now()}_${randomHex(6)}`,
    roomId: activeRoom.id,
    senderId: prefs.anonId,
    senderAlias: myAlias,
    senderColorIndex: myColor,
    mentions,
    isMine: true,
    text,
    kind,
    ts: Date.now(),
    replyTo: attachedReply,
  };

  const wirePayload = {
    type: "MSG",
    id: msg.id,
    senderId: prefs.anonId,
    senderAlias: myAlias,
    senderColorIndex: myColor,
    text: msg.text,
    kind: msg.kind,
    ts: msg.ts,
  };
  if (attachedReply) {
    wirePayload.replyTo = attachedReply;
  }
  if (mentions.length > 0) {
    wirePayload.mentions = mentions;
  }

  const envelope = await encryptRoomPacket(activeRoom.roomKey, wirePayload);

  if (!mqtt.publish(activeRoomTopic(activeRoom), envelope)) {
    showToast("Reconnecting to live relay… try again in a moment");
    return;
  }

  notifSounds.playOutgoingSent();
  activeMessages.push(msg);
  activeMessages.sort((a, b) => (a.ts || 0) - (b.ts || 0));
  renderChatMessages();
  await vault.saveMessage(
    activeRoom,
    msg,
    activeMessages.filter((m) => m.kind !== "SYSTEM").length,
    chatSeconds
  );
  refreshVaultCounts();
}

async function sendTypingSignal(isTyping) {
  if (!activeRoom) return;
  const payload = {
    type: "TYPING",
    senderId: prefs.anonId,
    typing: isTyping,
  };
  if (activeRoom.isGroup) {
    payload.senderAlias = myGroupAlias();
  }
  const env = await encryptRoomPacket(activeRoom.roomKey, payload);
  mqtt.publish(activeRoomTopic(activeRoom), env);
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
  mqtt.publish(activeRoomTopic(activeRoom), env);
  if (activeRoom.isGroup && activeRoom.hostId === prefs.anonId) {
    broadcastPublicGroupBeacon();
  }
}

async function finishSession(endedByMe, findNext = false) {
  const room = activeRoom;
  if (!room) {
    if (findNext) startLobbySearch();
    else switchView("viewHome");
    return;
  }
  const isGroup = Boolean(room.isGroup);
  const peakMembers = isGroup
    ? Math.max(Number(room.peakMembers || 1), Number(room.members?.size || 1))
    : 2;
  const duration = chatSeconds;
  const realMessages = activeMessages.filter((m) => m.kind !== "SYSTEM");
  const count = realMessages.length;
  const lastMsg = realMessages[realMessages.length - 1];
  const lastText = lastMsg?.text || "";
  const lastKind = lastMsg?.kind || "TEXT";

  stopActiveSession(endedByMe);
  clearInterval(clockInterval);

  if (room.reconnectCode?.length === 6 && !isGroup) {
    const label = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
    prefs.recentCodes = [
      { code: room.reconnectCode, topic: TOPIC_LABELS[room.topic] || "Any", time: label },
      ...prefs.recentCodes.filter((c) => c.code !== room.reconnectCode),
    ].slice(0, 8);
    savePrefs();
  }

  await vault.updateSessionEnd(room.id, duration, count, lastText, lastKind, peakMembers);
  await refreshVaultCounts();
  syncLobbyControls();

  if (findNext) {
    if (isGroup) startQuickJoinGroup();
    else startLobbySearch();
    return;
  }

  endedSummary = {
    roomId: room.id,
    isGroup,
    groupTitle: room.title || "",
    returnCode: room.reconnectCode,
    topic: TOPIC_LABELS[room.topic] || "Open",
    durationSeconds: duration,
    messageCount: count,
    endedByMe,
    peerId: isGroup ? null : room.peerId,
  };

  document.getElementById("endedHeadline").textContent = isGroup
    ? endedByMe
      ? `Left "${room.title}".`
      : "Circle session ended."
    : endedByMe
    ? "You ended the chat."
    : "Stranger disconnected.";
  document.getElementById("endedReturnCode").textContent = endedSummary.returnCode;
  document.getElementById("statDuration").textContent = formatDuration(duration);
  document.getElementById("statMessages").textContent = String(count);
  document.getElementById("statTopic").textContent = endedSummary.topic;

  const nextSpan = document.querySelector("#endedNextBtn span");
  if (nextSpan) {
    nextSpan.textContent = isGroup ? "Quick-join another circle" : "Talk to someone else";
  }
  const reconnBtn = document.getElementById("endedReconnectBtn");
  if (reconnBtn) {
    reconnBtn.textContent = isGroup ? `Rejoin circle #${endedSummary.returnCode}` : "Reconnect by code";
  }
  document.getElementById("endedReportBtn")?.classList.toggle("hidden", isGroup);

  switchView("viewEnded");
}

// ============================================================================
// 7. VECTOR NAPKIN SKETCH RENDERER & INTERACTIVE CANVAS
// ============================================================================
function inkHexFor(colorName) {
  const dark = prefs.darkMode;
  if (colorName === "TERRACOTTA") return dark ? "#E26D4B" : "#C8502D";
  if (colorName === "SAGE") return dark ? "#4CA980" : "#237A56";
  return dark ? "#F3EFEA" : "#1B1917";
}

function drawNormalizedStrokesToCanvas(canvas, strokes, cursor = null) {
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  const w = canvas.width;
  const h = canvas.height;
  const dark = prefs.darkMode;

  ctx.fillStyle = dark ? "#201E1B" : "#F6F1E7";
  ctx.fillRect(0, 0, w, h);

  // Subtle editorial notebook ruled lines
  ctx.strokeStyle = dark ? "#2D2A26" : "#E5DDD0";
  ctx.lineWidth = Math.max(1, w / 500);
  for (let i = 1; i <= 4; i++) {
    const y = (h / 5) * i;
    ctx.beginPath();
    ctx.moveTo(0, y);
    ctx.lineTo(w, y);
    ctx.stroke();
  }

  const scale = w / 360;
  for (const st of strokes) {
    const pts = st.points || st.p || [];
    if (pts.length < 2) continue;
    const colorKey = st.color || st.c || "INK";
    const widthKey = st.width || st.w || "FINE";
    const linePx = (widthKey === "BOLD" ? 4.6 : 2.2) * scale;

    ctx.strokeStyle = inkHexFor(colorKey);
    ctx.fillStyle = inkHexFor(colorKey);
    ctx.lineWidth = linePx;
    ctx.lineCap = "round";
    ctx.lineJoin = "round";

    if (pts.length < 4) {
      const x0 = (pts[0] / 1000) * w;
      const y0 = (pts[1] / 1000) * h;
      ctx.beginPath();
      ctx.arc(x0, y0, linePx * 0.6, 0, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.beginPath();
      let prevX = (pts[0] / 1000) * w;
      let prevY = (pts[1] / 1000) * h;
      ctx.moveTo(prevX, prevY);
      for (let i = 2; i + 1 < pts.length; i += 2) {
        const nx = (pts[i] / 1000) * w;
        const ny = (pts[i + 1] / 1000) * h;
        const midX = (prevX + nx) * 0.5;
        const midY = (prevY + ny) * 0.5;
        ctx.quadraticCurveTo(prevX, prevY, midX, midY);
        prevX = nx;
        prevY = ny;
      }
      ctx.lineTo(prevX, prevY);
      ctx.stroke();
    }
  }

  if (cursor) {
    const cx = (cursor.x / 1000) * w;
    const cy = (cursor.y / 1000) * h;
    const cHex = inkHexFor(cursor.color);
    ctx.save();
    ctx.globalAlpha = 0.25;
    ctx.fillStyle = cHex;
    ctx.beginPath();
    ctx.arc(cx, cy, 12 * scale * 0.6, 0, Math.PI * 2);
    ctx.fill();
    ctx.globalAlpha = 1;
    ctx.beginPath();
    ctx.arc(cx, cy, 4.5 * scale * 0.6, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  }
}

function renderLiveNapkinCanvas() {
  const canvas = document.getElementById("napkinCanvas");
  if (!canvas) return;
  drawNormalizedStrokesToCanvas(canvas, sketchStrokes, peerSketchCursor);
}

function bindNapkinSketchEvents() {
  const canvas = document.getElementById("napkinCanvas");
  if (!canvas) return;

  function pointerToNormalized(ev) {
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return [500, 500];
    const x = Math.max(0, Math.min(1000, Math.round(((ev.clientX - rect.left) / rect.width) * 1000)));
    const y = Math.max(0, Math.min(1000, Math.round(((ev.clientY - rect.top) / rect.height) * 1000)));
    return [x, y];
  }

  function broadcastStroke(stroke, done) {
    if (!activeRoom || stroke.points.length < 2) return;
    publishRoomEncrypted({
      type: "SKETCH_STROKE",
      senderId: prefs.anonId,
      strokeId: stroke.id,
      color: stroke.color,
      width: stroke.width,
      pts: stroke.points,
      done,
    });
  }

  canvas.addEventListener("pointerdown", (ev) => {
    ev.preventDefault();
    try {
      canvas.setPointerCapture(ev.pointerId);
    } catch {}
    const [nx, ny] = pointerToNormalized(ev);
    const stroke = {
      id: `st_${Date.now()}_${randomHex(6)}`,
      authorId: prefs.anonId,
      color: selectedSketchInk,
      width: selectedSketchWidth,
      points: [nx, ny],
    };
    drawingStroke = stroke;
    sketchStrokes.push(stroke);
    lastStrokeEmitMs = Date.now();
    renderLiveNapkinCanvas();
    broadcastStroke(stroke, false);
  });

  canvas.addEventListener("pointermove", (ev) => {
    if (!drawingStroke) return;
    ev.preventDefault();
    const [nx, ny] = pointerToNormalized(ev);
    const pts = drawingStroke.points;
    if (pts.length >= 480) return;
    const lx = pts[pts.length - 2];
    const ly = pts[pts.length - 1];
    if (Math.abs(nx - lx) + Math.abs(ny - ly) >= 6) {
      pts.push(nx, ny);
      renderLiveNapkinCanvas();
      const now = Date.now();
      if (now - lastStrokeEmitMs >= 85) {
        lastStrokeEmitMs = now;
        broadcastStroke(drawingStroke, false);
      }
    }
  });

  function finishStroke(ev) {
    if (!drawingStroke) return;
    ev.preventDefault();
    const finished = drawingStroke;
    drawingStroke = null;
    renderLiveNapkinCanvas();
    broadcastStroke(finished, true);
  }

  canvas.addEventListener("pointerup", finishStroke);
  canvas.addEventListener("pointercancel", finishStroke);
}

// ============================================================================
// 8. RENDERING & SAFE DOM BINDINGS (Zero innerHTML with user strings)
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
    if (activeRoom?.isGroup && chatSeconds % 2 === 0) {
      checkGroupRosterAndHostFailover();
    }
    updateChatHeaderStatus();
    if (sharedMusic.activeTrack && sharedMusic.hasJoinedListening) {
      updateNowPlayingSublineOnly();
    }
    if (!activeRoom?.isGroup && peerSeenAtMs > 0 && chatSeconds % 30 === 0) {
      const seenLabelEl = document.querySelector("#messagesList .ig-receipt.seen .ig-receipt-text");
      if (seenLabelEl) {
        seenLabelEl.textContent = formatInstagramSeenLabel(peerSeenAtMs);
      }
    }
  }, 1000);
}

function updateChatHeaderStatus() {
  const el = document.getElementById("chatSubStatus");
  if (!activeRoom) return;

  if (activeRoom.isGroup) {
    document.getElementById("chatPeerTitle").textContent = activeRoom.title || "Circle";
    const rosterBtn = document.getElementById("groupMembersBtn");
    const countSpan = document.getElementById("groupMembersCountText");
    if (rosterBtn && countSpan) {
      rosterBtn.classList.remove("hidden");
      countSpan.textContent = `${activeRoom.members.size}/${activeRoom.maxMembers}`;
    }

    const typingNames = Array.from(groupTypingPeers.values()).map((t) => t.alias);
    if (typingNames.length > 0) {
      el.textContent =
        typingNames.length === 1
          ? `${typingNames[0]} is typing…`
          : `${typingNames.slice(0, 2).join(", ")} typing…`;
      el.style.color = "var(--accent)";
      return;
    }

    const topicLabel = TOPIC_LABELS[activeRoom.topic] || "Open";
    let ambientSuffix = "";
    if (activeAmbientSound !== "NONE" && AMBIENT_SOUNDS[activeAmbientSound]) {
      const short = AMBIENT_SOUNDS[activeAmbientSound].shortLabel;
      ambientSuffix = isAmbientMutedLocally ? ` · ${short} (muted)` : ` · ${short}`;
    }
    el.textContent = `${activeRoom.members.size} online · ${topicLabel}${ambientSuffix}`;
    el.style.color = "";
    return;
  }

  document.getElementById("groupMembersBtn")?.classList.add("hidden");
  if (isStrangerTyping) {
    el.textContent = "typing…";
    el.style.color = "var(--accent)";
  } else {
    const topicLabel = TOPIC_LABELS[activeRoom?.topic] || "Open";
    let ambientSuffix = "";
    if (activeAmbientSound !== "NONE" && AMBIENT_SOUNDS[activeAmbientSound]) {
      const short = AMBIENT_SOUNDS[activeAmbientSound].shortLabel;
      ambientSuffix = isAmbientMutedLocally ? ` · ${short} (muted)` : ` · ${short}`;
    }
    el.textContent = `${formatDuration(chatSeconds)} · ${topicLabel}${ambientSuffix}`;
    el.style.color = "";
  }
}

function syncAmbientControls() {
  const btn = document.getElementById("ambientMuteBtn");
  const waveIcon = document.getElementById("iconAmbientWave");
  const mutedIcon = document.getElementById("iconAmbientMuted");
  const isActive = activeAmbientSound !== "NONE";
  btn.classList.toggle("hidden", !isActive);
  btn.classList.toggle("muted-local", isAmbientMutedLocally);
  waveIcon.classList.toggle("hidden", isAmbientMutedLocally);
  mutedIcon.classList.toggle("hidden", !isAmbientMutedLocally);

  const trayBtn = document.getElementById("openAmbientBtn");
  const trayDot = document.getElementById("trayAmbientLiveDot");
  const traySub = document.getElementById("trayAmbientSubtitle");
  trayBtn?.classList.toggle("is-live", isActive);
  if (trayDot && traySub) {
    trayDot.classList.toggle("hidden", !isActive);
    traySub.textContent = isActive
      ? AMBIENT_SOUNDS[activeAmbientSound].shortLabel
      : "Rain & vinyl";
  }
}

function syncMusicTrayIndicators() {
  const track = sharedMusic.activeTrack;
  const heroBtn = document.getElementById("openMusicDeckBtn");
  const dot = document.getElementById("trayMusicLiveDot");
  const sub = document.getElementById("trayMusicSubtitle");
  const act = document.getElementById("trayMusicAction");
  if (!dot || !sub || !act) return;

  const isActive = Boolean(track);
  heroBtn?.classList.toggle("is-live", isActive);
  dot.classList.toggle("hidden", !isActive);
  if (!track) {
    sub.textContent = "YouTube · Live radio · Full songs";
    act.textContent = "→";
  } else if (!sharedMusic.hasJoinedListening) {
    sub.textContent = `Join: ${track.title}`;
    act.textContent = "→";
  } else {
    sub.textContent = track.title;
    act.textContent = "→";
  }
}

function bindThumbImg(imgEl, glyphEl, url) {
  if (!imgEl || !glyphEl) return;
  if (url && /^https:\/\//i.test(url)) {
    if (imgEl.dataset.loadedSrc !== url) {
      imgEl.dataset.loadedSrc = url;
      imgEl.src = url;
    }
    imgEl.classList.remove("hidden");
    glyphEl.classList.add("hidden");
    imgEl.onerror = () => {
      imgEl.classList.add("hidden");
      glyphEl.classList.remove("hidden");
    };
  } else {
    imgEl.classList.add("hidden");
    glyphEl.classList.remove("hidden");
  }
}

function buildNowPlayingSubText() {
  const track = sharedMusic.activeTrack;
  if (!track) return "";
  let listenerCount = sharedMusic.peerListening ? 2 : 1;
  if (activeRoom?.isGroup) {
    listenerCount = Math.max(1, groupMusicListeners.size + (sharedMusic.hasJoinedListening ? 1 : 0));
  }
  const listeners = `${listenerCount} listening`;
  const timePart =
    track.sourceType === "RADIO"
      ? sharedMusic.isPlaying
        ? "LIVE"
        : "Paused"
      : sharedMusic.isPlaying
      ? formatDuration(Math.floor(estimatedMusicPositionSec()))
      : `Paused · ${formatDuration(Math.floor(estimatedMusicPositionSec()))}`;
  const srcPart = sourceShortLabel(track.sourceType);
  return `${listeners} · ${timePart} · ${srcPart}`;
}

function updateNowPlayingSublineOnly() {
  const subEl = document.getElementById("npSubText");
  if (subEl && sharedMusic.activeTrack) {
    subEl.textContent = buildNowPlayingSubText();
  }
}

function renderNowPlayingBar() {
  const bar = document.getElementById("nowPlayingBar");
  const inviteRow = document.getElementById("npInviteRow");
  const activeWrap = document.getElementById("npActiveWrap");
  if (!bar || !inviteRow || !activeWrap) return;

  const track = sharedMusic.activeTrack;
  if (!track || !activeRoom) {
    bar.classList.add("hidden");
    bar.classList.remove("expanded");
    return;
  }

  const thumbUrl = resolveTrackThumbUrl(track);

  // Mode A: One-tap consent invite strip when stranger starts music first
  if (!sharedMusic.hasJoinedListening) {
    if (sharedMusic.inviteDismissedForTrackId === track.trackId) {
      bar.classList.add("hidden");
      return;
    }
    bar.classList.remove("hidden", "expanded");
    inviteRow.classList.remove("hidden");
    activeWrap.classList.add("hidden");

    const whoPrefix = activeRoom?.isGroup ? "CIRCLE PUT ON" : "STRANGER PUT ON";
    document.getElementById("npInviteTag").textContent = `${whoPrefix} ${sourceShortLabel(
      track.sourceType
    ).toUpperCase()}`;
    document.getElementById("npInviteTitle").textContent = track.title;
    document.getElementById("npInviteSub").textContent = track.artist
      ? `${track.artist} · Tap Join to listen together`
      : "Tap Join once to listen & DJ together";
    bindThumbImg(
      document.getElementById("npInviteThumbImg"),
      document.getElementById("npInviteGlyph"),
      thumbUrl
    );
    return;
  }

  // Mode B: Active Co-DJ strip (keeps #ytPlayerHost mounted inside visible 16:9 viewport!)
  bar.classList.remove("hidden");
  const isYt = track.sourceType === "YOUTUBE";
  bar.classList.toggle("expanded", Boolean(isYt && sharedMusic.isExpanded));
  inviteRow.classList.add("hidden");
  activeWrap.classList.remove("hidden");

  document.getElementById("ytEmbedWrap").classList.toggle("hidden", !isYt);
  document.getElementById("npAudioThumbBox").classList.toggle("hidden", isYt);
  if (!isYt) {
    bindThumbImg(
      document.getElementById("npAudioThumbImg"),
      document.getElementById("npAudioGlyph"),
      thumbUrl
    );
  }

  document.getElementById("npPeerDot").classList.toggle(
    "connected",
    Boolean(sharedMusic.isPlaying)
  );
  document.getElementById("npTitleText").textContent = track.title;
  document.getElementById("npSubText").textContent = buildNowPlayingSubText();

  document.getElementById("npIconPlay").classList.toggle("hidden", Boolean(sharedMusic.isPlaying));
  document.getElementById("npIconPause").classList.toggle("hidden", !sharedMusic.isPlaying);

  document.getElementById("npIconUnmuted").classList.toggle(
    "hidden",
    Boolean(sharedMusic.isLocallyMuted)
  );
  document.getElementById("npIconMuted").classList.toggle("hidden", !sharedMusic.isLocallyMuted);
  document
    .getElementById("npMuteBtn")
    .classList.toggle("active-accent", Boolean(sharedMusic.isLocallyMuted));

  const expandBtn = document.getElementById("npExpandBtn");
  expandBtn.classList.toggle("hidden", !isYt);
  document.getElementById("npIconExpand").classList.toggle("hidden", Boolean(sharedMusic.isExpanded));
  document.getElementById("npIconCollapse").classList.toggle("hidden", !sharedMusic.isExpanded);

  const errRow = document.getElementById("npEmbedErrorRow");
  const hasEmbedErr = isYt && sharedMusic.embedErrorCode !== null;
  errRow.classList.toggle("hidden", !hasEmbedErr);
  if (hasEmbedErr) {
    document.getElementById("npOpenExternalLink").href = resolveTrackExternalUrl(track);
  }
}

function syncSketchIndicators() {
  const showPlusDot = Boolean(peerSketchOpen || sharedMusic.activeTrack);
  document.getElementById("plusSketchDot")?.classList.toggle("hidden", !showPlusDot);
  document.getElementById("openSketchpadBtn")?.classList.toggle("is-live", peerSketchOpen);
  document.getElementById("traySketchLiveDot")?.classList.toggle("hidden", !peerSketchOpen);
  const traySub = document.getElementById("traySketchSubtitle");
  if (traySub) {
    traySub.textContent = peerSketchOpen ? "Peer drawing" : "Live sketch";
  }
  const sheetDot = document.getElementById("sketchpadPeerDot");
  const sheetStatus = document.getElementById("sketchpadStatusText");
  if (sheetDot && sheetStatus) {
    sheetDot.classList.toggle("connected", peerSketchOpen);
    sheetStatus.textContent = peerSketchCursor
      ? "Stranger is sketching live…"
      : peerSketchOpen
      ? "Stranger has the napkin open"
      : "Strokes sync live as you draw";
  }
}

function renderSearchFilterTags() {
  const summaryEl = document.getElementById("activeFilterSummary");
  const regionLabel = prefs.region === "BANGLADESH" ? "Bangladesh" : "Global";
  const langLabel = LANG_LABELS[prefs.language] || "বাংলা / EN";
  const topicLabel = TOPIC_LABELS[prefs.topic] || "Open";
  summaryEl.textContent = `${regionLabel}  ·  ${langLabel}  ·  ${topicLabel}`;
}

function buildPendingBlindCardNode(session) {
  const card = document.createElement("div");
  card.className = "ritual-card";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const tag = document.createElement("span");
  tag.className = "ritual-tag";
  tag.textContent = "BLIND CARD · SEALED";
  const stateTag = document.createElement("span");
  stateTag.className = "mono-note";
  stateTag.textContent = session.mySealed ? "1/2 READY" : "YOUR TURN";
  head.append(tag, stateTag);

  const prompt = document.createElement("h4");
  prompt.className = "ritual-serif-prompt";
  prompt.textContent = session.prompt;

  const div = document.createElement("div");
  div.className = "ritual-divider";

  const desc = document.createElement("small");
  desc.className = "muted";
  if (session.mySealed) {
    desc.textContent =
      "Your answer is cryptographically sealed. Waiting for stranger to submit theirs so both reveal together…";
    card.append(head, prompt, div, desc);
  } else {
    desc.textContent =
      "Stranger has sealed their answer. Neither side is visible until you write yours.";
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "ritual-action-btn";
    btn.textContent = "Write secret answer & reveal both";
    btn.onclick = () => openBlindCardSheet(session.cardId);
    card.append(head, prompt, div, desc, btn);
  }
  return card;
}

function buildRevealedBlindCardNode(rawJson) {
  let payload;
  try {
    payload = JSON.parse(rawJson);
  } catch {
    return null;
  }
  if (!payload?.prompt) return null;

  const card = document.createElement("div");
  card.className = "ritual-card revealed";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const tag = document.createElement("span");
  tag.className = "ritual-tag live";
  tag.textContent = "BLIND CARD · REVEALED";
  const dot = document.createElement("span");
  dot.className = "status-dot connected";
  head.append(tag, dot);

  const prompt = document.createElement("h4");
  prompt.className = "ritual-serif-prompt";
  prompt.textContent = payload.prompt;

  const div = document.createElement("div");
  div.className = "ritual-divider";

  const dual = document.createElement("div");
  dual.className = "ritual-dual-block";

  const mineBox = document.createElement("div");
  mineBox.className = "ritual-answer-quote";
  const mineWho = document.createElement("span");
  mineWho.className = "ritual-answer-who";
  mineWho.textContent = "YOU";
  const mineBody = document.createElement("div");
  mineBody.className = "ritual-answer-body";
  mineBody.textContent = payload.mine || "";
  mineBox.append(mineWho, mineBody);

  const theirBox = document.createElement("div");
  theirBox.className = "ritual-answer-quote stranger";
  const theirWho = document.createElement("span");
  theirWho.className = "ritual-answer-who";
  theirWho.textContent = "STRANGER";
  const theirBody = document.createElement("div");
  theirBody.className = "ritual-answer-body";
  theirBody.textContent = payload.theirs || "";
  theirBox.append(theirWho, theirBody);

  dual.append(mineBox, theirBox);
  card.append(head, prompt, div, dual);
  return card;
}

function buildPendingCapsuleNode(session) {
  const card = document.createElement("div");
  card.className = "ritual-card";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const tag = document.createElement("span");
  tag.className = "ritual-tag";
  tag.textContent = "TRUST CAPSULE · LOCKED";
  const stateTag = document.createElement("span");
  stateTag.className = "mono-note";
  stateTag.textContent = session.mySealed ? "KEY 1/2" : "MUTUAL LOCK";
  head.append(tag, stateTag);

  const title = document.createElement("h4");
  title.className = "ritual-serif-prompt";
  title.textContent = session.label;

  const div = document.createElement("div");
  div.className = "ritual-divider";

  const desc = document.createElement("small");
  desc.className = "muted";
  if (session.mySealed) {
    desc.textContent =
      "Your capsule key is held safely on your browser. It opens only if the stranger also taps Unlock.";
    card.append(head, title, div, desc);
  } else {
    desc.textContent =
      "Stranger sealed a private note inside this capsule. It stays encrypted unless both of you unlock together.";
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "ritual-action-btn";
    btn.textContent = "Unlock together";
    btn.onclick = () => openTrustCapsuleModal(session.capsuleId);
    card.append(head, title, div, desc, btn);
  }
  return card;
}

function buildUnlockedCapsuleNode(rawJson) {
  let payload;
  try {
    payload = JSON.parse(rawJson);
  } catch {
    return null;
  }
  if (!payload?.label) return null;

  const card = document.createElement("div");
  card.className = "ritual-card revealed";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const tag = document.createElement("span");
  tag.className = "ritual-tag live";
  tag.textContent = "TRUST CAPSULE · UNLOCKED";
  const dot = document.createElement("span");
  dot.className = "status-dot connected";
  head.append(tag, dot);

  const title = document.createElement("h4");
  title.className = "ritual-serif-prompt";
  title.textContent = payload.label;

  const div1 = document.createElement("div");
  div1.className = "ritual-divider";

  const theirRow = document.createElement("div");
  theirRow.className = "capsule-keepsake-row";
  const theirCol = document.createElement("div");
  const theirWho = document.createElement("span");
  theirWho.className = "ritual-answer-who";
  theirWho.style.color = "var(--accent)";
  theirWho.textContent = "STRANGER'S KEEPSAKE";
  const theirVal = document.createElement("div");
  theirVal.className = "ritual-answer-body";
  theirVal.textContent = payload.theirs || "";
  theirCol.append(theirWho, theirVal);

  const copyBtn = document.createElement("button");
  copyBtn.type = "button";
  copyBtn.className = "outline-btn-sm";
  copyBtn.textContent = "Copy";
  copyBtn.onclick = async () => {
    try {
      await navigator.clipboard.writeText(payload.theirs || "");
      showToast("Keepsake copied");
    } catch {
      showToast(payload.theirs || "Copied");
    }
  };
  theirRow.append(theirCol, copyBtn);

  card.append(head, title, div1, theirRow);

  if (payload.mine) {
    const div2 = document.createElement("div");
    div2.className = "ritual-divider";
    const mineCol = document.createElement("div");
    const mineWho = document.createElement("span");
    mineWho.className = "ritual-answer-who";
    mineWho.textContent = "YOUR KEEPSAKE";
    const mineVal = document.createElement("small");
    mineVal.className = "block-muted";
    mineVal.textContent = payload.mine;
    mineCol.append(mineWho, mineVal);
    card.append(div2, mineCol);
  }
  return card;
}

function buildPinnedNapkinNode(rawJson) {
  let parsed;
  try {
    parsed = JSON.parse(rawJson);
  } catch {
    return null;
  }
  const strokes = Array.isArray(parsed?.strokes) ? parsed.strokes : [];
  if (strokes.length === 0) return null;

  const box = document.createElement("div");
  box.className = "pinned-napkin-card";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const label = document.createElement("span");
  label.className = "mono-note";
  label.textContent = "SHARED NAPKIN SKETCH";
  const count = document.createElement("small");
  count.className = "muted";
  count.textContent = `${strokes.length} strokes`;
  head.append(label, count);

  const canvas = document.createElement("canvas");
  canvas.className = "pinned-napkin-canvas";
  canvas.width = 640;
  canvas.height = 480;
  drawNormalizedStrokesToCanvas(canvas, strokes, null);

  box.append(head, canvas);
  return box;
}

function buildSharedTrackCardNode(rawJson, inLiveChat) {
  let track;
  try {
    track = JSON.parse(rawJson);
  } catch {
    return null;
  }
  if (!track?.title || !track?.mediaRef) return null;
  const cleanTrack = {
    trackId: String(track.trackId || `trk_saved_${randomHex(4)}`),
    sourceType: ["YOUTUBE", "RADIO", "PREVIEW"].includes(track.sourceType)
      ? track.sourceType
      : "YOUTUBE",
    title: String(track.title),
    artist: String(track.artist || ""),
    mediaRef: String(track.mediaRef),
    thumbnailUrl: String(track.thumbnailUrl || ""),
  };
  const thumbUrl = resolveTrackThumbUrl(cleanTrack);
  const extUrl = resolveTrackExternalUrl(cleanTrack);

  const card = document.createElement("div");
  card.className = "shared-track-card";

  const head = document.createElement("div");
  head.className = "ritual-card-head";
  const tag = document.createElement("span");
  tag.className = "ritual-tag";
  tag.textContent = `SHARED ${sourceShortLabel(cleanTrack.sourceType).toUpperCase()}`;
  const note = document.createElement("span");
  note.className = "mono-note";
  note.textContent = "STREAM ONLY";
  head.append(tag, note);

  const body = document.createElement("div");
  body.className = "shared-track-body";

  const thumbBox = document.createElement("div");
  thumbBox.className = "shared-track-thumb";
  const img = document.createElement("img");
  img.className = "np-thumb-img hidden";
  img.alt = "";
  const glyph = document.createElement("span");
  glyph.className = "np-glyph";
  glyph.textContent = "♫";
  thumbBox.append(img, glyph);
  bindThumbImg(img, glyph, thumbUrl);

  const meta = document.createElement("div");
  meta.className = "np-meta-col";
  const titleEl = document.createElement("strong");
  titleEl.className = "row-title";
  titleEl.textContent = cleanTrack.title;
  const artistEl = document.createElement("small");
  artistEl.className = "block-muted";
  artistEl.textContent = cleanTrack.artist || sourceShortLabel(cleanTrack.sourceType);
  meta.append(titleEl, artistEl);

  body.append(thumbBox, meta);

  const actions = document.createElement("div");
  actions.className = "shared-track-actions";

  if (inLiveChat && activeRoom) {
    const playBtn = document.createElement("button");
    playBtn.type = "button";
    playBtn.className = "outline-btn-sm";
    const isCurrent = sharedMusic.activeTrack?.mediaRef === cleanTrack.mediaRef;
    playBtn.textContent =
      isCurrent && !sharedMusic.hasJoinedListening ? "Join room" : "Play together";
    playBtn.onclick = () => {
      if (sharedMusic.activeTrack?.mediaRef === cleanTrack.mediaRef && !sharedMusic.hasJoinedListening) {
        joinSharedListening();
      } else {
        cueSharedTrack(cleanTrack, false);
      }
    };
    actions.appendChild(playBtn);
  }

  const extLink = document.createElement("a");
  extLink.className = "shared-track-link";
  extLink.href = extUrl;
  extLink.target = "_blank";
  extLink.rel = "noopener noreferrer";
  extLink.textContent =
    cleanTrack.sourceType === "YOUTUBE" ? "Open on YouTube ↗" : "Open stream ↗";
  actions.appendChild(extLink);

  card.append(head, body, actions);
  return card;
}

function createReplyIconButton(msg) {
  const btn = document.createElement("button");
  btn.type = "button";
  btn.className = "msg-reply-btn";
  btn.setAttribute("aria-label", "Reply to message");
  btn.title = "Reply";
  btn.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 17 4 12 9 7"></polyline><path d="M20 18v-2a4 4 0 0 0-4-4H4"></path></svg>`;
  btn.onclick = (e) => {
    e.stopPropagation();
    setReplyTarget(msg);
  };
  return btn;
}

function attachSwipeAndDoubleTapReply(rowEl, msg) {
  rowEl.ondblclick = (e) => {
    if (e.target.closest("button, a")) return;
    setReplyTarget(msg);
  };

  let startX = 0;
  let startY = 0;
  let tracking = false;
  let triggered = false;

  rowEl.addEventListener(
    "touchstart",
    (e) => {
      if (e.touches.length !== 1) return;
      startX = e.touches[0].clientX;
      startY = e.touches[0].clientY;
      tracking = true;
      triggered = false;
    },
    { passive: true }
  );

  rowEl.addEventListener(
    "touchmove",
    (e) => {
      if (!tracking || triggered || e.touches.length !== 1) return;
      const dx = e.touches[0].clientX - startX;
      const dy = e.touches[0].clientY - startY;
      if (Math.abs(dy) > 28 && Math.abs(dy) > Math.abs(dx)) {
        tracking = false;
        rowEl.style.transform = "";
        return;
      }
      const directional = msg.isMine ? -dx : dx;
      if (directional > 10) {
        const clamped = Math.min(48, directional * 0.65);
        rowEl.style.transform = `translateX(${msg.isMine ? -clamped : clamped}px)`;
        if (directional >= 52) {
          triggered = true;
          rowEl.style.transform = "";
          if (navigator.vibrate) {
            try {
              navigator.vibrate(12);
            } catch {}
          }
          setReplyTarget(msg);
        }
      }
    },
    { passive: true }
  );

  const resetSwipe = () => {
    tracking = false;
    rowEl.style.transform = "";
  };
  rowEl.addEventListener("touchend", resetSwipe, { passive: true });
  rowEl.addEventListener("touchcancel", resetSwipe, { passive: true });
}

function buildReplyContextNode(msg, containerScope, isGroupContext = false) {
  if (!msg.replyTo || !msg.replyTo.text) return null;
  const wrap = document.createElement("div");
  wrap.className = "msg-reply-context";

  const caption = document.createElement("span");
  caption.className = "msg-reply-caption";
  const quotedMine =
    msg.replyTo.senderId && prefs?.anonId
      ? msg.replyTo.senderId === prefs.anonId
      : false;

  const quotedAuthor = isGroupContext
    ? msg.replyTo.senderAlias || resolveGroupSenderAlias(msg.replyTo.senderId, "Member")
    : "Stranger";
  const msgAuthor = isGroupContext
    ? msg.senderAlias || resolveGroupSenderAlias(msg.senderId, "Member")
    : "Stranger";

  if (msg.isMine) {
    caption.textContent = quotedMine
      ? "You replied to yourself"
      : `You replied to ${quotedAuthor}`;
  } else {
    caption.textContent = quotedMine
      ? `${msgAuthor} replied to you`
      : isGroupContext
      ? `${msgAuthor} replied to ${quotedAuthor}`
      : "Stranger replied";
  }

  const pill = document.createElement("div");
  pill.className = "msg-reply-pill";
  pill.textContent = msg.replyTo.text;

  wrap.append(caption, pill);
  if (msg.replyTo.id) {
    wrap.onclick = () => scrollToQuotedMessage(msg.replyTo.id, containerScope);
  }
  return wrap;
}

function buildInstagramReceiptNode(receiptInfo) {
  const isSeen = receiptInfo && receiptInfo.type === "SEEN";
  const rec = document.createElement("div");
  rec.className = `ig-receipt ${isSeen ? "seen" : "sent"}`;
  if (isSeen) {
    rec.innerHTML = `<svg class="ig-receipt-eye" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7Z"></path><circle cx="12" cy="12" r="3"></circle></svg>`;
    const txt = document.createElement("span");
    txt.className = "ig-receipt-text";
    txt.textContent = receiptInfo.label || formatInstagramSeenLabel(peerSeenAtMs);
    rec.appendChild(txt);
  } else {
    const txt = document.createElement("span");
    txt.className = "ig-receipt-text";
    txt.textContent = "Sent";
    rec.appendChild(txt);
  }
  return rec;
}

function appendFormattedMessageText(targetEl, rawText, isGroupContext) {
  const text = String(rawText || "");
  if (!isGroupContext || !text.includes("@")) {
    targetEl.textContent = text;
    return;
  }
  const knownAliases = new Set([myGroupAlias()]);
  if (activeRoom?.isGroup) {
    for (const m of activeRoom.members.values()) {
      if (m.alias) knownAliases.add(m.alias);
    }
  }
  for (const m of activeMessages) {
    if (m.senderAlias) knownAliases.add(m.senderAlias);
  }
  const sortedAliases = Array.from(knownAliases)
    .filter((a) => a.length > 0)
    .sort((a, b) => b.length - a.length);

  if (sortedAliases.length === 0) {
    targetEl.textContent = text;
    return;
  }

  const escaped = sortedAliases.map((a) => a.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
  const regex = new RegExp(`(@(?:${escaped.join("|")}))(?![\\w])`, "gi");
  let lastIndex = 0;
  let match;
  while ((match = regex.exec(text)) !== null) {
    if (match.index > lastIndex) {
      targetEl.appendChild(document.createTextNode(text.slice(lastIndex, match.index)));
    }
    const span = document.createElement("span");
    span.className = "mention-token";
    span.textContent = match[1];
    targetEl.appendChild(span);
    lastIndex = match.index + match[1].length;
  }
  if (lastIndex < text.length) {
    targetEl.appendChild(document.createTextNode(text.slice(lastIndex)));
  }
}

function buildMessageDomNode(
  msg,
  inLiveChat = true,
  receiptInfo = null,
  containerScope = null,
  options = {}
) {
  const isGroupContext = Boolean(options.isGroupContext);
  const showSenderHeader = Boolean(options.showSenderHeader);

  if (msg.kind === "SYSTEM") {
    const sys = document.createElement("div");
    sys.className = "sys-note";
    sys.textContent = msg.text;
    return sys;
  }

  let specialCard = null;
  if (msg.kind === "BLIND_CARD") {
    specialCard = buildRevealedBlindCardNode(msg.text);
  } else if (msg.kind === "TRUST_CAPSULE") {
    specialCard = buildUnlockedCapsuleNode(msg.text);
  } else if (msg.kind === "NAPKIN_SKETCH") {
    specialCard = buildPinnedNapkinNode(msg.text);
  } else if (msg.kind === "SHARED_TRACK") {
    specialCard = buildSharedTrackCardNode(msg.text, inLiveChat);
  }

  if (specialCard) {
    if (msg.id) specialCard.dataset.msgId = msg.id;
    return specialCard;
  }

  const mentionedMe =
    isGroupContext &&
    !msg.isMine &&
    ((Array.isArray(msg.mentions) && msg.mentions.includes(prefs.anonId)) ||
      String(msg.text || "").toLowerCase().includes(`@${myGroupAlias().toLowerCase()}`));

  const row = document.createElement("div");
  row.className = `msg-row ${msg.isMine ? "mine" : "theirs"}${mentionedMe ? " mentioned-me" : ""}`;
  if (msg.id) row.dataset.msgId = msg.id;

  const stack = document.createElement("div");
  stack.className = "msg-stack";

  if (isGroupContext && !msg.isMine && showSenderHeader) {
    const hue = Number.isFinite(msg.senderColorIndex)
      ? Math.abs(msg.senderColorIndex) % 8
      : colorIndexForAnonId(msg.senderId);
    const alias = resolveGroupSenderAlias(msg.senderId, msg.senderAlias);
    const headerBtn = document.createElement("button");
    headerBtn.type = "button";
    headerBtn.className = `msg-sender-header member-hue-${hue}`;
    const dot = document.createElement("span");
    dot.className = `member-color-dot member-dot-${hue}`;
    const nameSpan = document.createElement("span");
    nameSpan.textContent = alias;
    headerBtn.append(dot, nameSpan);

    if (inLiveChat && activeRoom?.isGroup && activeRoom.hostId === msg.senderId) {
      const hostTag = document.createElement("span");
      hostTag.className = "msg-host-tag";
      hostTag.textContent = "HOST";
      headerBtn.appendChild(hostTag);
    }

    if (inLiveChat && activeRoom?.isGroup) {
      headerBtn.title = `Mention @${alias}`;
      headerBtn.onclick = () => {
        insertMentionIntoInput({ anonId: msg.senderId, alias });
      };
    }
    stack.appendChild(headerBtn);
  }

  const replyCtx = buildReplyContextNode(msg, containerScope, isGroupContext);
  if (replyCtx) {
    stack.appendChild(replyCtx);
  }

  const bubbleWrap = document.createElement("div");
  bubbleWrap.className = "msg-bubble-wrap";

  if (msg.kind === "REACTION") {
    const span = document.createElement("span");
    span.className = "msg-reaction";
    span.textContent = msg.text;
    bubbleWrap.appendChild(span);
  } else if (msg.kind === "ICEBREAKER" || msg.kind === "GAME_PROMPT") {
    const quote = document.createElement("div");
    quote.className = "msg-quote";
    const tag = document.createElement("small");
    tag.textContent = msg.kind === "ICEBREAKER" ? "Prompt" : "Game";
    const body = document.createElement("div");
    body.textContent = msg.text;
    quote.append(tag, body);
    bubbleWrap.appendChild(quote);
  } else {
    const bubble = document.createElement("div");
    bubble.className = "msg-bubble";
    appendFormattedMessageText(bubble, msg.text, isGroupContext);
    bubbleWrap.appendChild(bubble);
  }

  if (inLiveChat && activeRoom) {
    bubbleWrap.appendChild(createReplyIconButton(msg));
    attachSwipeAndDoubleTapReply(row, msg);
  }

  stack.appendChild(bubbleWrap);

  if (inLiveChat && msg.isMine && receiptInfo) {
    stack.appendChild(buildInstagramReceiptNode(receiptInfo));
  }

  row.appendChild(stack);
  return row;
}

function renderMessageNodes(container, messages, includeIntroBanner, isGroupContext = false) {
  container.replaceChildren();
  if (includeIntroBanner) {
    const sys = document.createElement("div");
    sys.className = "sys-note";
    sys.textContent =
      "Connected anonymously. Tap + to listen to music together, play games, sketch live, or tune soundscapes.";
    container.appendChild(sys);
  }
  let prevSpeakerId = null;
  for (const msg of messages) {
    const showSenderHeader =
      isGroupContext && !msg.isMine && msg.kind !== "SYSTEM" && msg.senderId !== prevSpeakerId;
    if (msg.kind !== "SYSTEM") {
      prevSpeakerId = msg.isMine ? prefs.anonId : msg.senderId;
    } else {
      prevSpeakerId = null;
    }
    container.appendChild(
      buildMessageDomNode(msg, includeIntroBanner, null, container, {
        isGroupContext,
        showSenderHeader,
      })
    );
  }
}

function renderChatMessages() {
  const list = document.getElementById("messagesList");
  list.replaceChildren();
  const isGroup = Boolean(activeRoom?.isGroup);

  const sys = document.createElement("div");
  sys.className = "sys-note";
  sys.textContent = isGroup
    ? "Encrypted group circle. Swipe or tap ↩ to reply, tap a name or type @ to mention, or tap + for shared music & games."
    : "Connected anonymously. Swipe or tap ↩ on any message to reply, or tap + to listen to music together.";
  list.appendChild(sys);

  // Filter out locally muted group members
  const visibleMessages = isGroup
    ? activeMessages.filter((m) => m.isMine || m.kind === "SYSTEM" || !activeRoom.mutedPeerIds.has(m.senderId))
    : activeMessages;

  // Compute Instagram-style Sent / Seen target message IDs for outgoing messages
  let lastMineId = null;
  let lastSeenMineId = null;
  let groupSeenNamesForLastSeen = [];

  for (const m of visibleMessages) {
    if (!m.isMine) continue;
    if (["BLIND_CARD", "TRUST_CAPSULE", "NAPKIN_SKETCH", "SHARED_TRACK", "SYSTEM"].includes(m.kind)) {
      continue;
    }
    lastMineId = m.id;
    if (isGroup) {
      const seenBy = [];
      for (const [peerId, sInfo] of groupSeenByPeer.entries()) {
        if (peerId === prefs.anonId) continue;
        if (Number(sInfo.seenUpToTs || 0) >= Number(m.ts || 0)) {
          seenBy.push(resolveGroupSenderAlias(peerId, sInfo.alias));
        }
      }
      if (seenBy.length > 0) {
        lastSeenMineId = m.id;
        groupSeenNamesForLastSeen = seenBy;
      }
    } else {
      const isSeen =
        (peerLastSeenTs > 0 && Number(m.ts || 0) <= peerLastSeenTs) ||
        (peerLastSeenMsgId && m.id === peerLastSeenMsgId);
      if (isSeen) {
        lastSeenMineId = m.id;
      }
    }
  }

  // Merge live messages + unrevealed blind cards + locked trust capsules chronologically
  const timeline = [];
  for (const m of visibleMessages) {
    timeline.push({ ts: m.ts || 0, kind: "MSG", data: m });
  }
  if (!isGroup) {
    for (const bc of activeBlindCards) {
      if (!bc.archived && !(bc.myAnswerPlain && bc.peerAnswerPlain)) {
        timeline.push({ ts: bc.ts || 0, kind: "PENDING_BC", data: bc });
      }
    }
    for (const cap of activeTrustCapsules) {
      if (!cap.archived && !(cap.myNotePlain && cap.peerNotePlain)) {
        timeline.push({ ts: cap.ts || 0, kind: "PENDING_CAP", data: cap });
      }
    }
  }
  timeline.sort((a, b) => a.ts - b.ts);

  let prevSpeakerId = null;
  for (const item of timeline) {
    if (item.kind === "MSG") {
      const msg = item.data;
      let receiptInfo = null;
      if (msg.isMine && msg.id) {
        if (msg.id === lastSeenMineId) {
          receiptInfo = {
            type: "SEEN",
            label: isGroup
              ? formatGroupSeenLabel(groupSeenNamesForLastSeen)
              : formatInstagramSeenLabel(peerSeenAtMs),
          };
        } else if (msg.id === lastMineId) {
          receiptInfo = { type: "SENT" };
        }
      }
      const showSenderHeader =
        isGroup && !msg.isMine && msg.kind !== "SYSTEM" && msg.senderId !== prevSpeakerId;
      if (msg.kind !== "SYSTEM") {
        prevSpeakerId = msg.isMine ? prefs.anonId : msg.senderId;
      } else {
        prevSpeakerId = null;
      }
      list.appendChild(
        buildMessageDomNode(msg, true, receiptInfo, list, {
          isGroupContext: isGroup,
          showSenderHeader,
        })
      );
    } else if (item.kind === "PENDING_BC") {
      prevSpeakerId = null;
      list.appendChild(buildPendingBlindCardNode(item.data));
    } else if (item.kind === "PENDING_CAP") {
      prevSpeakerId = null;
      list.appendChild(buildPendingCapsuleNode(item.data));
    }
  }

  if (isGroup && groupTypingPeers.size > 0) {
    const names = Array.from(groupTypingPeers.values()).map((t) => t.alias);
    const row = document.createElement("div");
    row.className = "msg-row theirs";
    const bubble = document.createElement("div");
    bubble.className = "msg-bubble";
    bubble.textContent =
      names.length === 1 ? `${names[0]} is typing…` : `${names.slice(0, 2).join(", ")} typing…`;
    row.appendChild(bubble);
    list.appendChild(row);
  } else if (!isGroup && isStrangerTyping) {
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

function renderAmbientModal() {
  const list = document.getElementById("ambientOptionsList");
  list.replaceChildren();
  for (const key of ["RAIN", "TRAIN", "VINYL", "NONE"]) {
    const meta = AMBIENT_SOUNDS[key];
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "hairline-item";

    const left = document.createElement("div");
    const title = document.createElement("strong");
    title.className = "row-title";
    if (activeAmbientSound === key) title.style.color = "var(--accent)";
    title.textContent = meta.title;
    const sub = document.createElement("small");
    sub.className = "block-muted";
    sub.textContent = meta.subtitle;
    left.append(title, sub);

    const right = document.createElement("span");
    right.className = "mono-accent";
    if (activeAmbientSound === key) {
      right.style.color = "var(--live)";
      right.textContent = "LIVE";
    } else {
      right.textContent = "Tune";
    }

    btn.append(left, right);
    btn.onclick = () => selectAmbientSound(key);
    list.appendChild(btn);
  }

  const muteBtn = document.getElementById("ambientLocalMuteBtn");
  const showMute = activeAmbientSound !== "NONE";
  muteBtn.classList.toggle("hidden", !showMute);
  muteBtn.textContent = isAmbientMutedLocally ? "Unmute on my browser" : "Mute on my browser only";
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
    desc.textContent =
      "Past 1-on-1 & group circle chats, shared songs, and pinned sketches appear here automatically.";
    empty.append(title, desc);
    listPane.appendChild(empty);
    return;
  }

  for (const sess of savedSessionsCache) {
    const row = document.createElement("div");
    row.className = "vault-card-row";

    const top = document.createElement("div");
    top.className = "row-between";
    const leftCluster = document.createElement("div");
    leftCluster.className = "live-cluster";
    if (sess.isGroup) {
      const gTag = document.createElement("span");
      gTag.className = "vault-group-tag";
      gTag.textContent = "GROUP";
      leftCluster.appendChild(gTag);
    }
    const badge = document.createElement("span");
    badge.className = "mono-accent";
    badge.textContent = sess.isGroup && sess.groupTitle
      ? `${sess.groupTitle} · #${sess.returnCode}`
      : `#${sess.returnCode} · ${TOPIC_LABELS[sess.topic] || "Open"}`;
    leftCluster.appendChild(badge);

    const dateEl = document.createElement("small");
    dateEl.className = "muted";
    dateEl.textContent = new Date(sess.updatedAt || Date.now()).toLocaleString([], {
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
    top.append(leftCluster, dateEl);

    const preview = document.createElement("div");
    preview.style.fontSize = "0.9rem";
    preview.style.color = "var(--text)";
    preview.textContent = sess.preview || "No messages exchanged";

    const meta = document.createElement("small");
    meta.className = "muted";
    const memberNote = sess.isGroup ? ` · peak ${sess.peakMembers || 1} members` : "";
    meta.textContent = `${sess.messageCount || 0} msgs · ${formatDuration(sess.durationSeconds || 0)}${memberNote}`;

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
  document.getElementById("vaultHeaderTitle").textContent = sess.isGroup
    ? `${sess.groupTitle || "Circle"} · #${sess.returnCode}`
    : `Stranger · #${sess.returnCode}`;
  document.getElementById("vaultHeaderSub").textContent = sess.isGroup
    ? `Group circle · ${TOPIC_LABELS[sess.topic] || "Open"} · Saved on browser`
    : `${TOPIC_LABELS[sess.topic] || "Open"} · Saved on browser`;

  const reconnBtn = document.getElementById("vaultReconnectBtn");
  if (reconnBtn) {
    reconnBtn.textContent = sess.isGroup
      ? `Rejoin circle #${sess.returnCode}`
      : "Reconnect using this code";
  }

  const msgs = await vault.getMessagesForRoom(sess.roomId);
  const threadBox = document.getElementById("vaultThreadMessages");
  renderMessageNodes(threadBox, msgs, false, Boolean(sess.isGroup));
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

  renderLiveNapkinCanvas();
  syncNotificationUiControls();
  if (activeRoom) renderChatMessages();
  if (activeVaultSession) openVaultDetail(activeVaultSession);
}

function renderGroupsHub() {
  const input = document.getElementById("groupAliasInput");
  const clearBtn = document.getElementById("clearGroupAliasBtn");
  const previewText = document.getElementById("groupAliasPreviewText");
  const dot = document.getElementById("groupAliasDot");

  const hasCustom = Boolean(prefs.nickname);
  if (input && document.activeElement !== input) {
    input.value = prefs.nickname || "";
  }
  if (clearBtn) {
    clearBtn.classList.toggle("hidden", !hasCustom);
  }
  const hue = myGroupColorIndex();
  if (dot) {
    dot.className = `member-color-dot member-dot-${hue}`;
  }
  if (previewText) {
    previewText.textContent = hasCustom
      ? myGroupAlias()
      : `${autoAliasForAnonId(prefs.anonId)} (auto)`;
  }
  renderPublicGroupsDirectory();
}

function renderPublicGroupsDirectory() {
  const listEl = document.getElementById("publicGroupsList");
  const countEl = document.getElementById("publicGroupsCountBadge");
  if (!listEl || !countEl) return;

  const items = Array.from(publicGroupsDirectory.values()).sort((a, b) => {
    const aOpen = a.memberCount < a.maxMembers ? 1 : 0;
    const bOpen = b.memberCount < b.maxMembers ? 1 : 0;
    if (aOpen !== bOpen) return bOpen - aOpen;
    return b.memberCount - a.memberCount;
  });

  countEl.textContent = `${items.length} active`;
  listEl.replaceChildren();

  if (items.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    const strong = document.createElement("strong");
    strong.textContent = "No public circles broadcasting right now";
    const sub = document.createElement("small");
    sub.className = "muted";
    sub.textContent =
      "Tap Quick-join or Create a circle above — anyone on Web or Android can drop in within seconds.";
    empty.append(strong, sub);
    listEl.appendChild(empty);
    return;
  }

  for (const item of items) {
    const isFull = item.memberCount >= item.maxMembers;
    const card = document.createElement("div");
    card.className = "group-dir-card";

    const top = document.createElement("div");
    top.className = "group-dir-top";

    const titleCol = document.createElement("div");
    const titleEl = document.createElement("strong");
    titleEl.className = "group-dir-title";
    titleEl.textContent = item.title;
    const codeSpan = document.createElement("div");
    codeSpan.className = "mono-note";
    codeSpan.textContent = `#${item.groupCode} · Host: ${item.hostAlias}`;
    titleCol.append(titleEl, codeSpan);

    const capBadge = document.createElement("span");
    capBadge.className = `group-cap-pill${isFull ? " full" : ""}`;
    capBadge.textContent = `${item.memberCount}/${item.maxMembers}`;

    top.append(titleCol, capBadge);

    const bottom = document.createElement("div");
    bottom.className = "group-dir-bottom";

    const tagsWrap = document.createElement("div");
    tagsWrap.className = "group-dir-tags";

    const topicPill = document.createElement("span");
    topicPill.className = "group-meta-tag";
    topicPill.textContent = TOPIC_LABELS[item.topic] || "Open";
    tagsWrap.appendChild(topicPill);

    const langPill = document.createElement("span");
    langPill.className = "group-meta-tag";
    langPill.textContent = LANG_LABELS[item.language] || "বাংলা / EN";
    tagsWrap.appendChild(langPill);

    if (Number(item.voiceCount || 0) > 0) {
      const voicePill = document.createElement("span");
      voicePill.className = "group-meta-tag voice-live-tag";
      voicePill.textContent = `Voice · ${item.voiceCount}`;
      tagsWrap.appendChild(voicePill);
    }

    if (item.activeMusicTitle) {
      const musicPill = document.createElement("span");
      musicPill.className = "group-meta-tag live-tag";
      musicPill.textContent = `♫ ${item.activeMusicTitle.slice(0, 24)}`;
      tagsWrap.appendChild(musicPill);
    } else if (item.activeGame && MINI_GAMES[item.activeGame]) {
      const gamePill = document.createElement("span");
      gamePill.className = "group-meta-tag live-tag";
      gamePill.textContent = MINI_GAMES[item.activeGame].title;
      tagsWrap.appendChild(gamePill);
    }

    const joinBtn = document.createElement("button");
    joinBtn.type = "button";
    joinBtn.className = isFull ? "outline-btn-sm" : "np-join-btn";
    joinBtn.disabled = isFull;
    joinBtn.textContent = isFull ? "Full" : "Join";
    joinBtn.onclick = () => requestJoinPublicGroup(item, false);

    bottom.append(tagsWrap, joinBtn);
    card.append(top, bottom);
    listEl.appendChild(card);
  }
}

function renderCreateGroupModal() {
  document.querySelectorAll("#createGroupVisibility .seg-btn").forEach((btn) => {
    const pub = btn.dataset.vis === "PUBLIC";
    btn.classList.toggle("selected", pub === createGroupFormState.isPublic);
  });
  const slider = document.getElementById("createGroupMaxInput");
  const maxLbl = document.getElementById("createGroupMaxLabel");
  if (slider) slider.value = String(createGroupFormState.maxMembers);
  if (maxLbl) maxLbl.textContent = `${createGroupFormState.maxMembers} people`;

  document.querySelectorAll("#createGroupTopicOptions .topic-tile").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.gtopic === createGroupFormState.topic);
  });
}

function renderGroupMembersModal() {
  if (!activeRoom?.isGroup) return;
  document.getElementById("groupModalTitle").textContent = activeRoom.title;
  document.getElementById("groupModalSub").textContent = `${activeRoom.members.size}/${
    activeRoom.maxMembers
  } online · ${activeRoom.isPublic ? "Public directory" : "Private code only"}`;
  document.getElementById("groupModalCode").textContent = `#${activeRoom.reconnectCode}`;

  const list = document.getElementById("groupMembersList");
  list.replaceChildren();

  const members = Array.from(activeRoom.members.values()).sort((a, b) => {
    if (a.anonId === activeRoom.hostId) return -1;
    if (b.anonId === activeRoom.hostId) return 1;
    return a.joinedAtMs - b.joinedAtMs;
  });

  const amIHost = activeRoom.hostId === prefs.anonId;
  const threshold = voteKickThresholdForRoom(activeRoom);

  for (const m of members) {
    const isMe = m.anonId === prefs.anonId;
    const isHost = m.anonId === activeRoom.hostId;
    const hue = Number.isFinite(m.colorIndex) ? m.colorIndex % 8 : colorIndexForAnonId(m.anonId);

    const row = document.createElement("div");
    row.className = "member-roster-row";

    const left = document.createElement("div");
    left.className = "member-roster-id";
    const dot = document.createElement("span");
    dot.className = `member-color-dot member-dot-${hue}`;
    const nameEl = document.createElement("strong");
    nameEl.className = `member-hue-${hue}`;
    nameEl.textContent = isMe ? `${myGroupAlias()} (You)` : m.alias;
    left.append(dot, nameEl);

    if (isHost) {
      const hostBadge = document.createElement("span");
      hostBadge.className = "msg-host-tag";
      hostBadge.textContent = "HOST";
      left.appendChild(hostBadge);
    }

    const actions = document.createElement("div");
    actions.className = "member-mod-actions";

    if (!isMe) {
      const mentionBtn = document.createElement("button");
      mentionBtn.type = "button";
      mentionBtn.className = "mod-chip-btn";
      mentionBtn.textContent = "@";
      mentionBtn.title = `Mention @${m.alias}`;
      mentionBtn.onclick = () => {
        document.getElementById("groupMembersModal").classList.add("hidden");
        insertMentionIntoInput(m);
      };
      actions.appendChild(mentionBtn);

      const isMuted = activeRoom.mutedPeerIds.has(m.anonId);
      const muteBtn = document.createElement("button");
      muteBtn.type = "button";
      muteBtn.className = `mod-chip-btn${isMuted ? " active" : ""}`;
      muteBtn.textContent = isMuted ? "Unmute" : "Mute";
      muteBtn.onclick = () => toggleMuteGroupMember(m.anonId);
      actions.appendChild(muteBtn);

      if (amIHost) {
        const kickBtn = document.createElement("button");
        kickBtn.type = "button";
        kickBtn.className = "mod-chip-btn danger";
        kickBtn.textContent = "Kick";
        kickBtn.onclick = () => hostKickMember(m.anonId);
        actions.appendChild(kickBtn);
      } else if (!isHost) {
        const voters = activeRoom.voteKicks.get(m.anonId);
        const count = voters ? voters.size : 0;
        const iVoted = voters ? voters.has(prefs.anonId) : false;
        const voteBtn = document.createElement("button");
        voteBtn.type = "button";
        voteBtn.className = `mod-chip-btn danger${iVoted ? " active" : ""}`;
        voteBtn.disabled = iVoted;
        voteBtn.textContent = count > 0 ? `Vote (${count}/${threshold})` : "Vote kick";
        voteBtn.onclick = () => voteKickMember(m.anonId);
        actions.appendChild(voteBtn);
      }

      const repBtn = document.createElement("button");
      repBtn.type = "button";
      repBtn.className = "mod-chip-btn";
      repBtn.textContent = "Block";
      repBtn.onclick = () => {
        document.getElementById("groupMembersModal").classList.add("hidden");
        reportOverridePeer = { peerId: m.anonId, alias: m.alias };
        renderReportReasons();
        document.getElementById("reportModal").classList.remove("hidden");
      };
      actions.appendChild(repBtn);
    }

    row.append(left, actions);
    list.appendChild(row);
  }
}

function renderIcebreakerModal() {
  const inChat = Boolean(activeRoom);
  const isGroup = Boolean(activeRoom?.isGroup);
  const headerTitle = document.getElementById("trayHeaderTitle");
  if (headerTitle) {
    headerTitle.textContent = inChat ? "Together." : "Starters.";
  }
  document.getElementById("ritualsTraySection").classList.toggle("hidden", !inChat);
  document.getElementById("openBlindCardBtn")?.classList.toggle("hidden", isGroup);
  document.getElementById("openTrustCapsuleBtn")?.classList.toggle("hidden", isGroup);
  syncMusicTrayIndicators();
  syncSketchIndicators();
  syncAmbientControls();

  const packChips = document.getElementById("packChips");
  const list = document.getElementById("promptCardsList");
  const gamesPane = document.getElementById("gamesTabPane");
  packChips.replaceChildren();
  list.replaceChildren();
  gamesPane.replaceChildren();

  const modes = [...Object.keys(ICEBREAKER_PACKS), "Games"];
  for (const modeName of modes) {
    const pill = document.createElement("button");
    pill.type = "button";
    pill.className = `tray-pill-btn ${modeName === activeIcebreakerPack ? "selected" : ""}`;
    pill.textContent = modeName;
    pill.onclick = () => {
      activeIcebreakerPack = modeName;
      renderIcebreakerModal();
    };
    packChips.appendChild(pill);
  }

  const isGamesMode = activeIcebreakerPack === "Games";
  list.classList.toggle("hidden", isGamesMode);
  gamesPane.classList.toggle("hidden", !isGamesMode);

  if (!isGamesMode) {
    for (const q of ICEBREAKER_PACKS[activeIcebreakerPack] || []) {
      const item = document.createElement("button");
      item.type = "button";
      item.className = "tray-prompt-row";
      const text = document.createElement("span");
      text.className = `tray-prompt-text ${activeIcebreakerPack === "Bangla" ? "bn-font" : ""}`.trim();
      text.textContent = q;
      const arrow = document.createElement("span");
      arrow.className = "tray-prompt-arrow";
      arrow.setAttribute("aria-hidden", "true");
      arrow.textContent = "→";
      item.append(text, arrow);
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
  } else {
    for (const [key, game] of Object.entries(MINI_GAMES)) {
      const tile = document.createElement("button");
      tile.type = "button";
      tile.className = "tray-game-tile";
      const title = document.createElement("strong");
      title.textContent = game.title;
      const sub = document.createElement("small");
      sub.textContent = game.subtitle;
      tile.append(title, sub);
      tile.onclick = () => {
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
      gamesPane.appendChild(tile);
    }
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

function buildDeckTrackRow(track, actionLabel = "Play") {
  const btn = document.createElement("button");
  btn.type = "button";
  btn.className = "deck-track-item";

  const left = document.createElement("div");
  left.className = "deck-track-left";

  const thumbBox = document.createElement("div");
  thumbBox.className = "np-thumb-chip";
  const img = document.createElement("img");
  img.className = "np-thumb-img hidden";
  img.alt = "";
  const glyph = document.createElement("span");
  glyph.className = "np-glyph";
  glyph.textContent = "♫";
  thumbBox.append(img, glyph);
  bindThumbImg(img, glyph, resolveTrackThumbUrl(track));

  const textCol = document.createElement("div");
  textCol.className = "deck-track-text";
  const titleEl = document.createElement("strong");
  titleEl.className = "np-title-line";
  const isActive = sharedMusic.activeTrack?.mediaRef === track.mediaRef;
  if (isActive) titleEl.style.color = "var(--accent)";
  titleEl.textContent = track.title;
  const subEl = document.createElement("small");
  subEl.className = "np-sub-line";
  subEl.textContent = track.artist || sourceShortLabel(track.sourceType);
  textCol.append(titleEl, subEl);

  left.append(thumbBox, textCol);

  const right = document.createElement("span");
  right.className = "mono-accent";
  if (isActive) {
    right.style.color = "var(--live)";
    right.textContent = "LIVE";
  } else {
    right.textContent = actionLabel;
  }

  btn.append(left, right);
  btn.onclick = () => cueSharedTrack(track, true);
  return btn;
}

function renderTrackListContainer(container, items, emptyTitle, emptySubtitle, actionLabel = "Play") {
  container.replaceChildren();
  if (isMusicSearching) {
    const loading = document.createElement("div");
    loading.className = "empty-state";
    const s = document.createElement("small");
    s.className = "muted";
    s.textContent = "Searching live directory…";
    loading.appendChild(s);
    container.appendChild(loading);
    return;
  }
  if (!items || items.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    const t = document.createElement("strong");
    t.textContent = emptyTitle;
    const d = document.createElement("small");
    d.className = "muted";
    d.textContent = emptySubtitle;
    empty.append(t, d);
    container.appendChild(empty);
    return;
  }
  for (const track of items) {
    container.appendChild(buildDeckTrackRow(track, actionLabel));
  }
}

function renderMusicDeckModal() {
  document.querySelectorAll("#musicDeckTabs .seg-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.mtab === activeMusicDeckTab);
  });
  document
    .getElementById("musicTabYoutube")
    .classList.toggle("hidden", activeMusicDeckTab !== "youtube");
  document
    .getElementById("musicTabRadio")
    .classList.toggle("hidden", activeMusicDeckTab !== "radio");
  document
    .getElementById("musicTabSongs")
    .classList.toggle("hidden", activeMusicDeckTab !== "songs");

  // Tab 1: YouTube search results + curated mixes
  const ytResultsWrap = document.getElementById("ytSearchResultsWrap");
  const ytResultsList = document.getElementById("ytSearchResultsList");
  if (ytResultsWrap && ytResultsList) {
    const showYtSearchBox =
      activeMusicDeckTab === "youtube" && (isMusicSearching || ytResultsCache.length > 0);
    ytResultsWrap.classList.toggle("hidden", !showYtSearchBox);
    if (showYtSearchBox) {
      renderTrackListContainer(
        ytResultsList,
        ytResultsCache,
        "No YouTube results",
        "Try another song title or paste a YouTube link",
        "Play"
      );
    }
  }

  const prevSearching = isMusicSearching;
  isMusicSearching = false;
  renderTrackListContainer(
    document.getElementById("curatedYtList"),
    CURATED_YOUTUBE_MIXES,
    "No mixes",
    "Search any YouTube song or paste a URL above",
    "Cue"
  );
  isMusicSearching = prevSearching;

  // Tab 2: Live Radio quick tags + station results
  const tagStrip = document.getElementById("radioQuickTags");
  tagStrip.replaceChildren();
  for (const tag of RADIO_QUICK_TAGS) {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = `quick-tag-btn ${selectedRadioQuickTag === tag ? "selected" : ""}`;
    chip.textContent = tag;
    chip.onclick = () => {
      selectedRadioQuickTag = tag;
      document.getElementById("radioSearchInput").value = tag;
      runRadioDirectorySearch(tag);
    };
    tagStrip.appendChild(chip);
  }
  renderTrackListContainer(
    document.getElementById("radioResultsList"),
    radioResultsCache,
    "No HTTPS live stations found",
    "Try Bangla, Lofi, Jazz, or Indie",
    "Tune"
  );

  // Tab 3: Full-Length Direct Audio Songs
  renderTrackListContainer(
    document.getElementById("songResultsList"),
    songResultsCache,
    "Stream complete full-length tracks",
    "Search full multi-minute indie, electronic & global songs — zero 30s limits, zero signup",
    "Play"
  );
}

async function runYouTubeSongSearch(query) {
  const q = String(query || "").trim();
  if (!q) return;
  setMusicSearchError(null);
  isMusicSearching = true;
  renderMusicDeckModal();
  try {
    ytResultsCache = await searchYouTubeSongsWeb(q);
  } catch (err) {
    setMusicSearchError(
      err?.message || "YouTube search unavailable right now — paste a direct YouTube link or try Full Songs."
    );
  } finally {
    isMusicSearching = false;
    renderMusicDeckModal();
  }
}

async function retryPlayableYouTubeVersionWeb() {
  const blocked = sharedMusic.activeTrack;
  if (!blocked || blocked.sourceType !== "YOUTUBE") return;
  showToast("Finding embed-ready full audio version…");
  const alt = await findPlayableYouTubeAlternativeWeb(blocked);
  if (alt) {
    attemptedWebEmbedFallbacks.add(alt.mediaRef);
    await cueSharedTrack(alt, false);
    showToast("Switched to playable full-song audio version");
  } else {
    showToast("Search another upload in the YouTube deck");
    openMusicDeckModal("youtube");
  }
}

async function runRadioDirectorySearch(query) {
  setMusicSearchError(null);
  isMusicSearching = true;
  renderMusicDeckModal();
  try {
    radioResultsCache = await searchRadioStationsWeb(query);
  } catch (err) {
    setMusicSearchError(err?.message || "Could not reach radio directory. Showing curated stations.");
    radioResultsCache = CURATED_RADIO_STATIONS;
  } finally {
    isMusicSearching = false;
    renderMusicDeckModal();
  }
}

async function runSongPreviewSearch(query) {
  const q = String(query || "").trim();
  if (!q) {
    setMusicSearchError("Type a song or artist name first");
    return;
  }
  setMusicSearchError(null);
  isMusicSearching = true;
  renderMusicDeckModal();
  try {
    songResultsCache = await searchFullAudioTracksWeb(q);
    if (songResultsCache.length === 0) {
      setMusicSearchError(
        `No direct audio streams matched "${q}" — search "${q}" in the YouTube tab for the full video song!`
      );
    }
  } catch (err) {
    setMusicSearchError(err?.message || "Full-track search unavailable right now — try the YouTube tab.");
  } finally {
    isMusicSearching = false;
    renderMusicDeckModal();
  }
}

// ============================================================================
// 9. EVENT LISTENERS & SUBTLE BACKDROP CANVAS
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
  const wasGroup = Boolean(activeVaultSession.isGroup);
  activeVaultSession = null;
  if (wasGroup) {
    document.getElementById("joinGroupCodeInput").value = code;
    switchView("viewGroups");
    startJoinGroupByCode(code);
  } else {
    document.getElementById("reconnectCodeInput").value = code;
    switchView("viewReconnect");
  }
};

// Groups Hub, Create Circle Modal & Circle Members Modal Listeners
document.getElementById("groupAliasInput").addEventListener("input", (e) => {
  prefs.nickname = sanitizeNickname(e.target.value);
  savePrefs();
  renderGroupsHub();
});

document.getElementById("clearGroupAliasBtn").onclick = () => {
  prefs.nickname = "";
  savePrefs();
  const input = document.getElementById("groupAliasInput");
  if (input) input.value = "";
  renderGroupsHub();
  showToast(`Switched to auto alias: ${myGroupAlias()}`);
};

document.getElementById("quickJoinGroupBtn").onclick = () => startQuickJoinGroup();

document.getElementById("openCreateGroupModalBtn").onclick = () => {
  createGroupFormState.topic = prefs.topic || "ANY";
  renderCreateGroupModal();
  document.getElementById("createGroupModal").classList.remove("hidden");
  document.getElementById("createGroupTitleInput")?.focus();
};

document.getElementById("closeCreateGroupModalBtn").onclick = () =>
  document.getElementById("createGroupModal").classList.add("hidden");

document.querySelectorAll("#groupTitlePresets .quick-tag-btn").forEach((btn) => {
  btn.onclick = () => {
    const input = document.getElementById("createGroupTitleInput");
    if (input) input.value = btn.dataset.gtitle || "";
  };
});

document.querySelectorAll("#createGroupVisibility .seg-btn").forEach((btn) => {
  btn.onclick = () => {
    createGroupFormState.isPublic = btn.dataset.vis === "PUBLIC";
    renderCreateGroupModal();
  };
});

document.getElementById("groupCapMinusBtn").onclick = () => {
  createGroupFormState.maxMembers = Math.max(3, createGroupFormState.maxMembers - 1);
  renderCreateGroupModal();
};

document.getElementById("groupCapPlusBtn").onclick = () => {
  createGroupFormState.maxMembers = Math.min(12, createGroupFormState.maxMembers + 1);
  renderCreateGroupModal();
};

document.getElementById("createGroupMaxInput").addEventListener("input", (e) => {
  createGroupFormState.maxMembers = Math.max(3, Math.min(12, Number(e.target.value || 8)));
  renderCreateGroupModal();
});

document.querySelectorAll("#createGroupTopicOptions .topic-tile").forEach((btn) => {
  btn.onclick = () => {
    createGroupFormState.topic = btn.dataset.gtopic || "ANY";
    renderCreateGroupModal();
  };
});

document.getElementById("confirmCreateGroupBtn").onclick = () => {
  const titleVal = document.getElementById("createGroupTitleInput").value.trim();
  document.getElementById("createGroupModal").classList.add("hidden");
  createAndEnterGroupRoom({
    title: titleVal,
    isPublic: createGroupFormState.isPublic,
    maxMembers: createGroupFormState.maxMembers,
    topic: createGroupFormState.topic,
  });
};

document.getElementById("joinGroupCodeForm").onsubmit = (e) => {
  e.preventDefault();
  const code = document.getElementById("joinGroupCodeInput").value;
  startJoinGroupByCode(code);
};

document.getElementById("roomCodeBadge").onclick = async () => {
  if (!activeRoom?.reconnectCode) return;
  if (activeRoom.isGroup) {
    renderGroupMembersModal();
    document.getElementById("groupMembersModal").classList.remove("hidden");
    return;
  }
  try {
    await navigator.clipboard.writeText(activeRoom.reconnectCode);
    showToast(`Copied code #${activeRoom.reconnectCode}`);
  } catch {
    showToast(`Code: #${activeRoom.reconnectCode}`);
  }
};

document.getElementById("groupMembersBtn").onclick = () => {
  if (!activeRoom?.isGroup) return;
  renderGroupMembersModal();
  document.getElementById("groupMembersModal").classList.remove("hidden");
};

document.getElementById("closeGroupMembersModalBtn").onclick = () =>
  document.getElementById("groupMembersModal").classList.add("hidden");

document.getElementById("copyGroupCodeBtn").onclick = async () => {
  if (!activeRoom?.reconnectCode) return;
  try {
    await navigator.clipboard.writeText(activeRoom.reconnectCode);
    showToast(`Room code ${activeRoom.reconnectCode} copied`);
  } catch {
    showToast(`Code: ${activeRoom.reconnectCode}`);
  }
};

document.getElementById("shareGroupLinkBtn").onclick = async () => {
  if (!activeRoom?.reconnectCode) return;
  const inviteUrl = `https://talkstrangerss.netlify.app/?group=${activeRoom.reconnectCode}`;
  if (navigator.share) {
    try {
      await navigator.share({
        title: `Join "${activeRoom.title}" on TalkStrangers`,
        text: `Join our anonymous circle "${activeRoom.title}" with code #${activeRoom.reconnectCode}:`,
        url: inviteUrl,
      });
      return;
    } catch {}
  }
  try {
    await navigator.clipboard.writeText(inviteUrl);
    showToast("Circle invite link copied");
  } catch {
    showToast(inviteUrl);
  }
};

// Group Circle Live Voice Strip, Push-to-Talk & Voice Stage Modal Controls
document.getElementById("cvJoinVoiceBtn").onclick = () => joinGroupVoiceLounge();
document.getElementById("cvIdleStageBtn").onclick = () => openGroupVoiceModal();
document.getElementById("cvOpenStageBtn").onclick = () => openGroupVoiceModal();
document.getElementById("closeGroupVoiceModalBtn").onclick = () =>
  document.getElementById("groupVoiceModal").classList.add("hidden");

document.getElementById("cvMicToggleBtn").onclick = () => {
  const isOpenMic = groupVoice.myRole === "SPEAKER" && groupVoice.myMicMode === "OPEN_MIC";
  setGroupVoiceMicMode(isOpenMic ? "MUTED" : "OPEN_MIC");
};

document.getElementById("cvDeafenBtn").onclick = () => toggleGroupVoiceDeafen();
document.getElementById("gvModalDeafenBtn").onclick = () => toggleGroupVoiceDeafen();
document.getElementById("cvLeaveVoiceBtn").onclick = () => leaveGroupVoiceLounge(false);

document.getElementById("gvPrimaryActionBtn").onclick = () => {
  if (groupVoice.inVoice) {
    leaveGroupVoiceLounge(false);
    document.getElementById("groupVoiceModal").classList.add("hidden");
  } else {
    joinGroupVoiceLounge();
  }
};

document.querySelectorAll("#gvMicModeSegment .seg-btn").forEach((btn) => {
  btn.onclick = () => setGroupVoiceMicMode(btn.dataset.vmode || "MUTED");
});

document.querySelectorAll("#gvPitchSegment .seg-btn").forEach((btn) => {
  btn.onclick = () => setGroupVoicePitchPreset(btn.dataset.vpitch || "NATURAL");
});

document.getElementById("gvCleanAudioBtn").onclick = () => toggleGroupVoiceCleanAudio();

document.getElementById("gvOutputSinkSelect").onchange = (e) => {
  groupVoiceEngine.applyOutputSink(e.target.value);
};

function bindPushToTalkButton(btnId) {
  const el = document.getElementById(btnId);
  if (!el) return;
  el.addEventListener("pointerdown", (e) => {
    e.preventDefault();
    try {
      el.setPointerCapture(e.pointerId);
    } catch {}
    beginVoicePushToTalk();
  });
  const release = () => endVoicePushToTalk();
  el.addEventListener("pointerup", release);
  el.addEventListener("pointercancel", release);
  el.addEventListener("lostpointercapture", release);
  el.addEventListener("contextmenu", (e) => e.preventDefault());
}

bindPushToTalkButton("cvPttHoldBtn");
bindPushToTalkButton("gvModalPttBtn");

window.addEventListener("keydown", (e) => {
  if (e.code !== "Space" || e.repeat) return;
  if (!activeRoom?.isGroup || !groupVoice.inVoice || groupVoice.myMicMode !== "PUSH_TO_TALK") return;
  const tag = String(document.activeElement?.tagName || "").toUpperCase();
  if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || document.activeElement?.isContentEditable) {
    return;
  }
  e.preventDefault();
  beginVoicePushToTalk();
});

window.addEventListener("keyup", (e) => {
  if (e.code === "Space" && groupVoice.isPttPressed) {
    endVoicePushToTalk();
  }
});

window.addEventListener("blur", () => {
  if (groupVoice.isPttPressed) {
    endVoicePushToTalk();
  }
});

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
  const wasGroupJoin = Boolean(pendingGroupJoin || quickJoinScanTimer);
  cancelSearch();
  switchView(wasGroupJoin ? "viewGroups" : "viewHome");
};

document.getElementById("submitReconnectBtn").onclick = () => {
  const code = document.getElementById("reconnectCodeInput").value;
  const note = document.getElementById("reconnectNoteInput").value;
  startReconnectMatch(code, note);
};

// Notification & Sound controls + Reply cancel + Focus/Visibility Seen tracking
document.getElementById("topbarNotifyBtn").onclick = () => toggleOrRequestNotifications();
document.getElementById("chatNotifyBtn").onclick = () => toggleOrRequestNotifications();
document.getElementById("settingsNotifBtn").onclick = () => toggleOrRequestNotifications();
document.getElementById("settingsSoundBtn").onclick = () => toggleNotificationSoundsOnly();
document.getElementById("cancelReplyBtn").onclick = () => clearReplyTarget();

window.addEventListener("pointerdown", () => notifSounds.unlock(), { passive: true, once: true });
window.addEventListener("keydown", () => notifSounds.unlock(), { passive: true, once: true });

window.addEventListener("focus", () => {
  resetUnreadTabBadge();
  syncNotificationUiControls();
  emitSeenForLatestIncomingIfVisible();
});

document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible") {
    resetUnreadTabBadge();
    syncNotificationUiControls();
    emitSeenForLatestIncomingIfVisible();
  }
});

// Chat actions
document.getElementById("composerForm").onsubmit = (e) => {
  e.preventDefault();
  sendChatMessage();
};

document.getElementById("messageInput").addEventListener("keydown", (e) => {
  if (e.key === "Escape") {
    const mentionBar = document.getElementById("mentionSuggestBar");
    if (mentionBar && !mentionBar.classList.contains("hidden")) {
      e.preventDefault();
      hideMentionSuggestions();
      return;
    }
    if (activeReplyTarget) {
      e.preventDefault();
      clearReplyTarget();
    }
  }
});

document.getElementById("toggleReactionsBtn").onclick = () => {
  document.getElementById("reactionStrip").classList.toggle("hidden");
};

document.getElementById("ambientMuteBtn").onclick = () => toggleLocalAmbientMute();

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

  updateMentionSuggestionsFromInput();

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
document.getElementById("endedNextBtn").onclick = () => {
  if (endedSummary?.isGroup) startQuickJoinGroup();
  else startLobbySearch();
};
document.getElementById("endedOpenVaultBtn").onclick = () => openVaultView(endedSummary?.roomId || null);
document.getElementById("endedReconnectBtn").onclick = () => {
  if (endedSummary?.isGroup) {
    if (endedSummary.returnCode) {
      document.getElementById("joinGroupCodeInput").value = endedSummary.returnCode;
      switchView("viewGroups");
      startJoinGroupByCode(endedSummary.returnCode);
    } else {
      switchView("viewGroups");
    }
    return;
  }
  if (endedSummary?.returnCode) {
    document.getElementById("reconnectCodeInput").value = endedSummary.returnCode;
  }
  switchView("viewReconnect");
};
document.getElementById("endedHomeBtn").onclick = () =>
  switchView(endedSummary?.isGroup ? "viewGroups" : "viewHome");

// [+] Ritual Tray & Icebreaker sheet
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

// Shared Rituals Modal Listeners
document.getElementById("openBlindCardBtn").onclick = () => openBlindCardSheet(null);
document.getElementById("closeBlindCardModalBtn").onclick = () => {
  respondingBlindCardId = null;
  document.getElementById("blindCardModal").classList.add("hidden");
};
document.getElementById("shuffleBlindPromptBtn").onclick = () => {
  blindPromptCursor = (blindPromptCursor + 1) % BLIND_CARD_PROMPTS.length;
  document.getElementById("blindPromptInput").value = BLIND_CARD_PROMPTS[blindPromptCursor];
};
document.getElementById("submitBlindCardBtn").onclick = () => submitBlindCard();

document.getElementById("openTrustCapsuleBtn").onclick = () => openTrustCapsuleModal(null);
document.getElementById("closeTrustCapsuleModalBtn").onclick = () => {
  unlockingCapsuleId = null;
  document.getElementById("trustCapsuleModal").classList.add("hidden");
};
document.querySelectorAll("#capsuleLabelPresets .topic-tile").forEach((btn) => {
  btn.onclick = () => {
    document.querySelectorAll("#capsuleLabelPresets .topic-tile").forEach((b) => b.classList.remove("selected"));
    btn.classList.add("selected");
    document.getElementById("capsuleLabelInput").value = btn.dataset.label;
  };
});
document.getElementById("submitTrustCapsuleBtn").onclick = () => submitTrustCapsule();

document.getElementById("openSketchpadBtn").onclick = () => openSketchpadModal();
document.getElementById("closeSketchpadModalBtn").onclick = () => closeSketchpadModal();

document.querySelectorAll(".ink-swatch-btn").forEach((btn) => {
  btn.onclick = () => {
    document.querySelectorAll(".ink-swatch-btn").forEach((b) => b.classList.remove("selected"));
    btn.classList.add("selected");
    selectedSketchInk = btn.dataset.ink || "INK";
  };
});
document.querySelectorAll(".nib-btn").forEach((btn) => {
  btn.onclick = () => {
    document.querySelectorAll(".nib-btn").forEach((b) => b.classList.remove("selected"));
    btn.classList.add("selected");
    selectedSketchWidth = btn.dataset.nib || "FINE";
  };
});
document.getElementById("sketchClearBtn").onclick = () => {
  sketchStrokes = [];
  peerSketchCursor = null;
  renderLiveNapkinCanvas();
  publishRoomEncrypted({ type: "SKETCH_CLEAR", senderId: prefs.anonId });
};
document.getElementById("sketchPinBtn").onclick = async () => {
  if (!activeRoom) return;
  if (sketchStrokes.length === 0) {
    showToast("Sketch something on the napkin first");
    return;
  }
  const encoded = JSON.stringify({
    sketchId: `sk_${Date.now()}_${randomHex(6)}`,
    strokes: sketchStrokes.map((s) => ({
      c: s.color,
      w: s.width,
      p: s.points,
    })),
  });
  await sendChatMessage(encoded, "NAPKIN_SKETCH");
  sketchStrokes = [];
  peerSketchCursor = null;
  renderLiveNapkinCanvas();
  publishRoomEncrypted({ type: "SKETCH_CLEAR", senderId: prefs.anonId });
  closeSketchpadModal();
  showToast("Napkin sketch pinned to chat & saved");
};

document.getElementById("openAmbientBtn").onclick = () => openAmbientModal();
document.getElementById("closeAmbientModalBtn").onclick = () =>
  document.getElementById("ambientModal").classList.add("hidden");
document.getElementById("ambientLocalMuteBtn").onclick = () => toggleLocalAmbientMute();

// Shared Listening Room (Now Playing Bar + 3-Tab Music Deck)
document.getElementById("openMusicDeckBtn").onclick = () => openMusicDeckModal();
document.getElementById("closeMusicDeckModalBtn").onclick = () =>
  document.getElementById("musicDeckModal").classList.add("hidden");

document.querySelectorAll("#musicDeckTabs .seg-btn").forEach((btn) => {
  btn.onclick = () => {
    activeMusicDeckTab = btn.dataset.mtab || "youtube";
    setMusicSearchError(null);
    renderMusicDeckModal();
  };
});

document.getElementById("ytUrlInput").oninput = (e) => {
  const val = String(e.target.value || "").trim();
  const btn = document.getElementById("cueYtUrlBtn");
  if (btn && !btn.disabled) {
    btn.textContent = extractYouTubeVideoId(val) ? "Play" : "Search";
  }
};

document.getElementById("ytUrlForm").onsubmit = async (e) => {
  e.preventDefault();
  const input = document.getElementById("ytUrlInput");
  const raw = input.value.trim();
  if (!raw) {
    setMusicSearchError("Search any song/artist name or paste a YouTube link");
    return;
  }
  setMusicSearchError(null);
  const submitBtn = document.getElementById("cueYtUrlBtn");
  if (extractYouTubeVideoId(raw)) {
    submitBtn.disabled = true;
    submitBtn.textContent = "Loading…";
    try {
      const track = await resolveYouTubeTrackWeb(raw);
      if (track) {
        input.value = "";
        await cueSharedTrack(track, true);
      }
    } finally {
      submitBtn.disabled = false;
      submitBtn.textContent = "Search";
    }
    return;
  }

  submitBtn.disabled = true;
  submitBtn.textContent = "Finding…";
  try {
    await runYouTubeSongSearch(raw);
  } finally {
    submitBtn.disabled = false;
    submitBtn.textContent = extractYouTubeVideoId(input.value.trim()) ? "Play" : "Search";
  }
};

document.getElementById("radioSearchForm").onsubmit = (e) => {
  e.preventDefault();
  const q = document.getElementById("radioSearchInput").value.trim();
  selectedRadioQuickTag = RADIO_QUICK_TAGS.find((t) => t.toLowerCase() === q.toLowerCase()) || "";
  runRadioDirectorySearch(q);
};

document.getElementById("songSearchForm").onsubmit = (e) => {
  e.preventDefault();
  const q = document.getElementById("songSearchInput").value.trim();
  runSongPreviewSearch(q);
};

document.getElementById("npJoinBtn").onclick = () => joinSharedListening();
document.getElementById("npDismissBtn").onclick = () => dismissMusicInvite();
document.getElementById("npMetaBtn").onclick = () => openMusicDeckModal();
document.getElementById("npDeckBtn").onclick = () => openMusicDeckModal();
document.getElementById("npPlayPauseBtn").onclick = () => toggleSharedMusicPlayPause();
document.getElementById("npMuteBtn").onclick = () => toggleLocalMusicMute();
document.getElementById("npExpandBtn").onclick = () => toggleMusicVideoExpanded();
document.getElementById("npStopBtn").onclick = () => stopSharedMusic(true);
document.getElementById("npTryPlayableBtn").onclick = () => retryPlayableYouTubeVersionWeb();
document.getElementById("npSwitchTrackBtn").onclick = () => openMusicDeckModal();

// Report sheet
document.getElementById("reportChatBtn").onclick = () => {
  if (activeRoom?.isGroup) {
    renderGroupMembersModal();
    document.getElementById("groupMembersModal").classList.remove("hidden");
    showToast("Select a circle member to mute, vote-kick, or block");
    return;
  }
  reportOverridePeer = null;
  renderReportReasons();
  document.getElementById("reportModal").classList.remove("hidden");
};
document.getElementById("endedReportBtn").onclick = () => {
  reportOverridePeer = null;
  renderReportReasons();
  document.getElementById("reportModal").classList.remove("hidden");
};
document.getElementById("closeReportModalBtn").onclick = () => {
  reportOverridePeer = null;
  document.getElementById("reportModal").classList.add("hidden");
};

document.getElementById("confirmReportBtn").onclick = () => {
  document.getElementById("reportModal").classList.add("hidden");
  const override = reportOverridePeer;
  reportOverridePeer = null;
  const peerId = override?.peerId || activeRoom?.peerId || endedSummary?.peerId;
  const alsoBlock = document.getElementById("reportAlsoBlockCheck").checked;
  if (peerId && !prefs.blockedIds.includes(peerId)) {
    prefs.blockedIds = [...prefs.blockedIds, peerId].slice(-100);
    savePrefs();
    syncLobbyControls();
  }
  if (override && activeRoom?.isGroup) {
    activeRoom.mutedPeerIds.add(override.peerId);
    if (activeRoom.hostId === prefs.anonId) {
      hostKickMember(override.peerId);
    } else {
      renderChatMessages();
    }
    showToast(`Reported & blocked ${override.alias}`);
    return;
  }
  showToast("Reported & blocked on this browser");
  if (alsoBlock && activeRoom && !activeRoom.isGroup) {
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
bindNapkinSketchEvents();
syncLobbyControls();
startWallpaperCanvas();
initRelay();
refreshVaultCounts();
