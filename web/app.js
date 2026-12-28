import { initializeApp, getApps } from "https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  onAuthStateChanged,
  signOut as fbSignOut,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-auth.js";
import {
  getFirestore,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  limit,
  getDocs,
  onSnapshot,
  runTransaction,
  writeBatch,
  serverTimestamp,
  increment,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js";

const DEFAULT_PROJECT_ID = "gen-lang-client-0333220624";
const DEFAULT_DB_ID = "ai-studio-android-twostran-c525a5de-3cdb-48f9-b714-a901ab10284d";
const STORAGE_PREFS_KEY = "talk_stranges_prefs_v1";
const STORAGE_FB_KEY = "talk_stranges_fb_config_v1";

const WAITING_LINES = [
  "Brewing a cup of cha while finding your stranger…",
  "Zero profiles. Zero history. Just two minds crossing paths.",
  "Scanning the midnight signal across Bangladesh & beyond…",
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

// --- Local State ---
const prefs = loadLocalPrefs();
let fbApp = null;
let auth = null;
let db = null;
let currentUser = null;
let pendingAction = null;

let unsubProfile = null;
let unsubReconnects = null;
let unsubTicket = null;
let unsubRoom = null;
let unsubMessages = null;

let activeTicketId = null;
let activeRoomId = null;
let activeRoom = null;
let activeMessages = [];
let blockedUids = [];
let myReconnectRequests = [];
let endedSummary = null;

let searchSeconds = 0;
let chatSeconds = 0;
let timerInterval = null;
let typingTimeout = null;
let lastTypingSent = false;
let activeIcebreakerPack = "Bangla";
let selectedReportReason = "HARASSMENT";

// --- Helpers ---
function loadLocalPrefs() {
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_PREFS_KEY) || "{}");
    return {
      darkMode: raw.darkMode !== false,
      region: raw.region || "BANGLADESH",
      language: raw.language || "BOTH",
      topic: raw.topic || "ANY",
      wallpaper: raw.wallpaper || "OBSIDIAN",
      recentCodes: Array.isArray(raw.recentCodes) ? raw.recentCodes : [],
    };
  } catch {
    return {
      darkMode: true,
      region: "BANGLADESH",
      language: "BOTH",
      topic: "ANY",
      wallpaper: "OBSIDIAN",
      recentCodes: [],
    };
  }
}

function saveLocalPrefs() {
  localStorage.setItem(STORAGE_PREFS_KEY, JSON.stringify(prefs));
}

function randomCode(len = 6) {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  let out = "";
  for (let i = 0; i < len; i++) out += chars[Math.floor(Math.random() * chars.length)];
  return out;
}

function ticketCode() {
  return "TS" + Math.floor(1000 + Math.random() * 9000);
}

function generateRoomId() {
  return `room_${Date.now()}_${Math.floor(1000 + Math.random() * 9000)}`;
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
    return "⚠️ Heads up: this looks like an email address. Keep your identity private.";
  }
  if (/(?:\+?880[\s-]?|0)1[3-9][\s-]?\d{2}[\s-]?\d{3}[\s-]?\d{3}/.test(text) || /\+?\d[\d\s\-()]{8,}\d/.test(text)) {
    return "⚠️ Heads up: this looks like a phone number. Avoid sharing contact info.";
  }
  if (/(instagram\.com|facebook\.com|fb\.com|t\.me|wa\.me|whatsapp|telegram)/i.test(text)) {
    return "⚠️ Reminder: sharing social links removes your anonymity.";
  }
  return null;
}

function showToast(msg) {
  const el = document.getElementById("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(showToast._t);
  showToast._t = setTimeout(() => el.classList.add("hidden"), 3000);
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
}

// --- Firebase Setup (Shared API with Android) ---
function initFirebaseFromStoredConfig() {
  const stored = window.TALK_STRANGES_FIREBASE_CONFIG || JSON.parse(localStorage.getItem(STORAGE_FB_KEY) || "null");
  const btn = document.getElementById("apiConfigBtn");
  const dot = document.getElementById("apiStatusDot");
  const txt = document.getElementById("apiStatusText");

  if (!stored || !stored.apiKey) {
    dot.classList.remove("connected");
    txt.textContent = "Setup API";
    return false;
  }

  try {
    if (getApps().length === 0) {
      fbApp = initializeApp({
        apiKey: stored.apiKey,
        authDomain: stored.authDomain || `${stored.projectId || DEFAULT_PROJECT_ID}.firebaseapp.com`,
        projectId: stored.projectId || DEFAULT_PROJECT_ID,
      });
    } else {
      fbApp = getApps()[0];
    }
    auth = getAuth(fbApp);
    db = getFirestore(fbApp, stored.databaseId || DEFAULT_DB_ID);

    dot.classList.add("connected");
    txt.textContent = "API Live";
    if (btn) btn.classList.add("hidden");

    onAuthStateChanged(auth, (user) => {
      currentUser = user;
      updateAuthUi();
      if (user) {
        startAuthedStreams(user.uid);
        if (pendingAction === "START_CHAT") {
          pendingAction = null;
          startSearch();
        } else if (pendingAction === "OPEN_RECONNECT") {
          pendingAction = null;
          switchView("viewReconnect");
        }
      } else {
        stopAuthedStreams();
      }
    });
    return true;
  } catch (err) {
    showError("Firebase API config error: " + err.message);
    return false;
  }
}

async function autoDiscoverFirebaseConfig() {
  const candidates = [
    new URL("./firebase-config.json", import.meta.url).href,
    new URL("./google-services.json", import.meta.url).href,
    new URL("../app/google-services.json", import.meta.url).href,
  ];
  for (const url of candidates) {
    try {
      const res = await fetch(url, { cache: "no-store" });
      if (!res.ok) continue;
      const json = await res.json();
      if (json?.apiKey) {
        const cfg = {
          apiKey: json.apiKey,
          projectId: json.projectId || DEFAULT_PROJECT_ID,
          authDomain: json.authDomain || `${json.projectId || DEFAULT_PROJECT_ID}.firebaseapp.com`,
          databaseId: json.databaseId || DEFAULT_DB_ID,
        };
        localStorage.setItem(STORAGE_FB_KEY, JSON.stringify(cfg));
        return initFirebaseFromStoredConfig();
      }
      const projectId = json?.project_info?.project_id;
      const apiKey = json?.client?.[0]?.api_key?.[0]?.current_key || "";
      if (apiKey && projectId && projectId !== "remixed-project-id") {
        const cfg = {
          apiKey,
          projectId,
          authDomain: `${projectId}.firebaseapp.com`,
          databaseId: DEFAULT_DB_ID,
        };
        localStorage.setItem(STORAGE_FB_KEY, JSON.stringify(cfg));
        return initFirebaseFromStoredConfig();
      }
    } catch {
      // Try next candidate path
    }
  }
  return false;
}

async function triggerGoogleSignIn(afterAction = null) {
  if (!auth) {
    const autoConnected = await autoDiscoverFirebaseConfig();
    if (!autoConnected || !auth) {
      pendingAction = afterAction;
      document.getElementById("apiModal").classList.remove("hidden");
      showToast("Load google-services.json or paste API key first");
      return;
    }
  }
  try {
    pendingAction = afterAction;
    const provider = new GoogleAuthProvider();
    await signInWithPopup(auth, provider);
    showToast("Verified! Identity hidden as Stranger.");
  } catch (err) {
    pendingAction = null;
    if (err?.code === "auth/unauthorized-domain") {
      showError(
        `Add "${window.location.hostname}" in Firebase Console → Authentication → Settings → Authorized domains (project ${DEFAULT_PROJECT_ID}) to enable Google Sign-In.`
      );
    } else {
      showError(err.message || "Google Sign-In cancelled or blocked by popup settings.");
    }
  }
}

function updateAuthUi() {
  const banner = document.getElementById("authBannerCard");
  const signOutBtn = document.getElementById("signOutBtn");
  if (currentUser) {
    banner.classList.add("hidden");
    signOutBtn.classList.remove("hidden");
  } else {
    banner.classList.remove("hidden");
    signOutBtn.classList.add("hidden");
  }
}

// --- Firestore Streams (1:1 Parity with Android Repository & firestore.rules) ---
async function startAuthedStreams(uid) {
  stopAuthedStreams();
  const userRef = doc(db, "users", uid);
  try {
    const snap = await getDoc(userRef);
    if (!snap.exists()) {
      await setDoc(userRef, {
        userId: uid,
        region: prefs.region,
        language: prefs.language,
        themeMode: prefs.darkMode ? "DARK" : "LIGHT",
        wallpaperId: prefs.wallpaper,
        totalChats: 0,
        blockedUids: [],
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
  } catch (e) {
    console.warn("Profile init:", e);
  }

  unsubProfile = onSnapshot(userRef, (snap) => {
    if (!snap.exists()) return;
    const data = snap.data();
    blockedUids = Array.isArray(data.blockedUids) ? data.blockedUids : [];
    document.getElementById("blockedCountLabel").textContent = `${blockedUids.length} hidden from future matches`;
    const badge = document.getElementById("totalChatsBadge");
    if ((data.totalChats || 0) > 0) {
      badge.textContent = `${data.totalChats} chats`;
      badge.classList.remove("hidden");
    }
  });

  const reqQuery = query(collection(db, "reconnect_requests"), where("senderId", "==", uid));
  unsubReconnects = onSnapshot(reqQuery, (snap) => {
    myReconnectRequests = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    renderReconnectRequests();
  });
}

function stopAuthedStreams() {
  if (unsubProfile) unsubProfile();
  if (unsubReconnects) unsubReconnects();
  unsubProfile = null;
  unsubReconnects = null;
  stopSessionListeners();
}

function stopSessionListeners() {
  if (unsubTicket) unsubTicket();
  if (unsubRoom) unsubRoom();
  if (unsubMessages) unsubMessages();
  unsubTicket = null;
  unsubRoom = null;
  unsubMessages = null;
  clearInterval(timerInterval);
  clearTimeout(typingTimeout);
  lastTypingSent = false;
}

// --- Matchmaking ---
async function startSearch() {
  if (!currentUser || !db) {
    triggerGoogleSignIn("START_CHAT");
    return;
  }
  showError(null);
  stopSessionListeners();
  activeTicketId = null;
  activeRoomId = null;
  activeRoom = null;
  activeMessages = [];
  searchSeconds = 0;

  document.getElementById("queueTicketLabel").textContent = "JOINING QUEUE";
  document.getElementById("searchTimer").textContent = "00:00";
  renderActiveFilters();
  switchView("viewSearching");

  timerInterval = setInterval(() => {
    searchSeconds++;
    document.getElementById("searchTimer").textContent = formatDuration(searchSeconds);
    const qIdx = Math.floor(searchSeconds / 4) % WAITING_LINES.length;
    document.getElementById("waitingQuote").textContent = WAITING_LINES[qIdx];
  }, 1000);

  try {
    const uid = currentUser.uid;
    const waitingSnap = await getDocs(
      query(collection(db, "matchmaking"), where("status", "==", "WAITING"), limit(20))
    );

    const candidates = waitingSnap.docs
      .map((d) => ({ id: d.id, ...d.data() }))
      .filter((t) => t.ownerId && t.ownerId !== uid && !blockedUids.includes(t.ownerId))
      .sort((a, b) => scoreCandidate(b) - scoreCandidate(a));

    for (const candidate of candidates) {
      const ticketRef = doc(db, "matchmaking", candidate.id);
      const roomId = generateRoomId();
      const reconnectCode = randomCode(6);
      const roomRef = doc(db, "rooms", roomId);

      let claimed = false;
      try {
        claimed = await runTransaction(db, async (tx) => {
          const live = await tx.get(ticketRef);
          if (!live.exists() || live.data().status !== "WAITING" || live.data().ownerId === uid) {
            return false;
          }
          const ownerId = live.data().ownerId;
          tx.update(ticketRef, {
            status: "MATCHED",
            roomId,
            matchedWith: uid,
            updatedAt: serverTimestamp(),
          });
          tx.set(roomRef, {
            participantUids: [ownerId, uid],
            status: "ACTIVE",
            region: candidate.region,
            language: candidate.language,
            topic: candidate.topic,
            reconnectCode,
            activeGame: "NONE",
            gamePromptIndex: 0,
            messageCount: 0,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          return true;
        });
      } catch {
        claimed = false;
      }

      if (claimed) {
        enterRoom(roomId);
        return;
      }
    }

    // Create WAITING ticket
    const newTicketRef = doc(collection(db, "matchmaking"));
    const tCode = ticketCode();
    await setDoc(newTicketRef, {
      ownerId: uid,
      ticketCode: tCode,
      region: prefs.region,
      language: prefs.language,
      topic: prefs.topic,
      status: "WAITING",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    activeTicketId = newTicketRef.id;
    document.getElementById("queueTicketLabel").textContent = `QUEUE #${tCode}`;

    unsubTicket = onSnapshot(newTicketRef, async (snap) => {
      if (!snap.exists()) return;
      const data = snap.data();
      if (data.status === "MATCHED" && data.roomId) {
        const matchedRoomId = data.roomId;
        try { await deleteDoc(newTicketRef); } catch {}
        enterRoom(matchedRoomId);
      }
    });
  } catch (err) {
    stopSessionListeners();
    switchView("viewHome");
    showError(err.message || "Matchmaking failed.");
  }
}

function scoreCandidate(c) {
  let s = 0;
  if (c.region === prefs.region || prefs.region === "GLOBAL" || c.region === "GLOBAL") s += 3;
  if (c.language === prefs.language || prefs.language === "BOTH" || c.language === "BOTH") s += 2;
  if (c.topic === prefs.topic || prefs.topic === "ANY" || c.topic === "ANY") s += 1;
  return s;
}

async function cancelSearch() {
  const tid = activeTicketId;
  activeTicketId = null;
  stopSessionListeners();
  switchView("viewHome");
  if (tid && db) {
    try {
      const ref = doc(db, "matchmaking", tid);
      const snap = await getDoc(ref);
      if (snap.exists() && snap.data().status === "WAITING") {
        await updateDoc(ref, { status: "CANCELLED", updatedAt: serverTimestamp() });
      }
      await deleteDoc(ref);
    } catch {}
  }
}

// --- Active Chat Room ---
function enterRoom(roomId) {
  stopSessionListeners();
  activeRoomId = roomId;
  activeMessages = [];
  chatSeconds = 0;
  document.getElementById("messagesList").innerHTML =
    `<div class="sys-pill">Connected with a random stranger. Say hi — or tap ✨ for an icebreaker!</div>`;
  switchView("viewChat");

  if (currentUser && db) {
    updateDoc(doc(db, "users", currentUser.uid), {
      totalChats: increment(1),
      updatedAt: serverTimestamp(),
    }).catch(() => {});
  }

  timerInterval = setInterval(() => {
    chatSeconds++;
    updateChatHeaderMeta();
  }, 1000);

  const roomRef = doc(db, "rooms", roomId);
  unsubRoom = onSnapshot(roomRef, (snap) => {
    if (!snap.exists()) return;
    activeRoom = { id: snap.id, ...snap.data() };
    document.getElementById("roomCodeBadge").textContent = `#${activeRoom.reconnectCode || "------"}`;
    updateChatHeaderMeta();
    renderMiniGameBanner();
    if (activeRoom.status === "ENDED") {
      transitionToEnded(activeRoom.endedBy === currentUser?.uid);
    }
  });

  const msgQuery = query(
    collection(db, "rooms", roomId, "messages"),
    where("participantUids", "array-contains", currentUser.uid)
  );
  unsubMessages = onSnapshot(msgQuery, (snap) => {
    activeMessages = snap.docs
      .map((d) => ({ id: d.id, ...d.data() }))
      .sort((a, b) => (a.createdAt?.toMillis?.() || Number.MAX_SAFE_INTEGER) - (b.createdAt?.toMillis?.() || Number.MAX_SAFE_INTEGER));
    renderMessages();
  });
}

function updateChatHeaderMeta() {
  const el = document.getElementById("chatSubStatus");
  const strangerTyping = activeRoom?.typingUid && activeRoom.typingUid !== currentUser?.uid;
  if (strangerTyping) {
    el.textContent = "typing…";
    el.style.color = "var(--primary)";
  } else {
    el.textContent = `${formatDuration(chatSeconds)} · ${(activeRoom?.topic || prefs.topic).replace("_", " ")}`;
    el.style.color = "var(--text-muted)";
  }
}

function renderMessages() {
  const container = document.getElementById("messagesList");
  container.innerHTML = `<div class="sys-pill">Connected with a random stranger. Say hi — or tap ✨ for an icebreaker!</div>`;
  for (const m of activeMessages) {
    const isMine = m.senderId === currentUser?.uid;
    const row = document.createElement("div");
    row.className = `msg-row ${isMine ? "mine" : "theirs"}`;

    if (m.kind === "REACTION") {
      const span = document.createElement("div");
      span.className = "msg-reaction";
      span.textContent = m.text;
      row.appendChild(span);
    } else if (m.kind === "ICEBREAKER" || m.kind === "GAME_PROMPT") {
      const b = document.createElement("div");
      b.className = "msg-bubble special";
      const label = document.createElement("small");
      label.textContent = m.kind === "ICEBREAKER" ? "ICEBREAKER" : "MINI-GAME";
      const body = document.createElement("div");
      body.textContent = m.text;
      b.append(label, body);
      row.appendChild(b);
    } else {
      const b = document.createElement("div");
      b.className = "msg-bubble";
      b.textContent = m.text;
      row.appendChild(b);
    }
    container.appendChild(row);
  }
  container.scrollTop = container.scrollHeight;
}

async function sendChatMessage(text, kind = "TEXT") {
  const trimmed = String(text || "").trim();
  if (!trimmed || !activeRoom || !activeRoomId || activeRoom.status !== "ACTIVE" || !currentUser) return;
  try {
    const batch = writeBatch(db);
    const msgRef = doc(collection(db, "rooms", activeRoomId, "messages"));
    const roomRef = doc(db, "rooms", activeRoomId);
    batch.set(msgRef, {
      senderId: currentUser.uid,
      participantUids: activeRoom.participantUids,
      text: trimmed.slice(0, 1000),
      kind,
      createdAt: serverTimestamp(),
    });
    batch.update(roomRef, {
      messageCount: increment(1),
      typingUid: null,
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
  } catch (err) {
    showToast("Could not send message: " + err.message);
  }
}

function renderMiniGameBanner() {
  const banner = document.getElementById("miniGameBanner");
  const gameKey = activeRoom?.activeGame;
  if (!gameKey || gameKey === "NONE" || !MINI_GAMES[gameKey]) {
    banner.classList.add("hidden");
    return;
  }
  const game = MINI_GAMES[gameKey];
  const idx = Math.max(0, Number(activeRoom.gamePromptIndex || 0)) % game.prompts.length;
  document.getElementById("gameBannerTitle").textContent = `${game.emoji} ${game.title.toUpperCase()}`;
  document.getElementById("gameBannerPrompt").textContent = game.prompts[idx];
  banner.classList.remove("hidden");
}

async function leaveOrNext(findNext) {
  const room = activeRoom;
  const roomId = activeRoomId;
  if (!room || !roomId) {
    if (findNext) startSearch();
    else switchView("viewHome");
    return;
  }
  try {
    await updateDoc(doc(db, "rooms", roomId), {
      status: "ENDED",
      endedBy: currentUser.uid,
      typingUid: null,
      updatedAt: serverTimestamp(),
    });
  } catch {}

  if (findNext) {
    saveRecentReturnCode(room);
    await wipeZeroHistory(roomId);
    startSearch();
  } else {
    transitionToEnded(true);
  }
}

async function transitionToEnded(endedByMe) {
  const room = activeRoom;
  const roomId = activeRoomId;
  if (!room) return;
  const peerUid = (room.participantUids || []).find((u) => u !== currentUser?.uid) || null;
  endedSummary = {
    roomId,
    returnCode: room.reconnectCode || "------",
    topic: room.topic || "ANY",
    duration: chatSeconds,
    messages: activeMessages.length,
    peerUid,
  };
  stopSessionListeners();
  saveRecentReturnCode(room);

  document.getElementById("endedHeadline").textContent = endedByMe ? "You left the chat" : "Stranger disconnected";
  document.getElementById("endedReturnCode").textContent = endedSummary.returnCode;
  document.getElementById("statDuration").textContent = formatDuration(endedSummary.duration);
  document.getElementById("statMessages").textContent = String(endedSummary.messages);
  document.getElementById("statTopic").textContent = endedSummary.topic.replace("_", " ");
  switchView("viewEnded");

  if (roomId) await wipeZeroHistory(roomId);
}

async function wipeZeroHistory(roomId) {
  if (!db || !currentUser) return;
  try {
    const msgs = await getDocs(
      query(collection(db, "rooms", roomId, "messages"), where("participantUids", "array-contains", currentUser.uid))
    );
    const batch = writeBatch(db);
    msgs.docs.forEach((d) => batch.delete(d.ref));
    await batch.commit();
    await deleteDoc(doc(db, "rooms", roomId));
  } catch {}
}

function saveRecentReturnCode(room) {
  if (!room?.reconnectCode || room.reconnectCode.length !== 6) return;
  const label = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  prefs.recentCodes = [
    { code: room.reconnectCode, topic: room.topic || "ANY", time: label },
    ...prefs.recentCodes.filter((c) => c.code !== room.reconnectCode),
  ].slice(0, 6);
  saveLocalPrefs();
  renderRecentCodes();
}

// --- UI Rendering & Event Bindings ---
function syncLobbyControls() {
  document.documentElement.setAttribute("data-theme", prefs.darkMode ? "dark" : "light");
  document.getElementById("themeToggleBtn").textContent = prefs.darkMode ? "☀️" : "🌙";
  document.getElementById("themeModeDesc").textContent = prefs.darkMode
    ? "Obsidian dark theme active"
    : "Paper light theme active";

  document.querySelectorAll("#regionOptions .choice-card").forEach((b) =>
    b.classList.toggle("selected", b.dataset.region === prefs.region)
  );
  document.querySelectorAll("#languageOptions .choice-card").forEach((b) =>
    b.classList.toggle("selected", b.dataset.lang === prefs.language)
  );
  document.querySelectorAll("#topicOptions .vibe-chip").forEach((b) =>
    b.classList.toggle("selected", b.dataset.topic === prefs.topic)
  );
  document.querySelectorAll("#wallpaperOptions .wallpaper-card").forEach((b) =>
    b.classList.toggle("selected", b.dataset.wp === prefs.wallpaper)
  );
  document.getElementById("localCodesCountLabel").textContent = `${prefs.recentCodes.length} saved on this browser`;
  renderRecentCodes();
}

function renderActiveFilters() {
  const wrap = document.getElementById("activeFilterPills");
  wrap.innerHTML = "";
  [prefs.region, prefs.language, prefs.topic.replace("_", " ")].forEach((t) => {
    const s = document.createElement("span");
    s.className = "filter-tag";
    s.textContent = t;
    wrap.appendChild(s);
  });
}

function renderRecentCodes() {
  const sec = document.getElementById("recentCodesSection");
  const list = document.getElementById("recentCodesList");
  if (!prefs.recentCodes.length) {
    sec.classList.add("hidden");
    return;
  }
  sec.classList.remove("hidden");
  list.innerHTML = "";
  prefs.recentCodes.forEach((item) => {
    const btn = document.createElement("button");
    btn.className = "vibe-chip";
    btn.textContent = `#${item.code} · ${item.time}`;
    btn.onclick = () => {
      document.getElementById("reconnectCodeInput").value = item.code;
    };
    list.appendChild(btn);
  });
}

function renderReconnectRequests() {
  const sub = document.getElementById("reconnectSubtitle");
  const openCount = myReconnectRequests.filter((r) => r.status === "OPEN").length;
  sub.textContent = openCount > 0
    ? `${openCount} active reconnect request(s)`
    : "Enter a 6-character Return Code to reconnect";

  const list = document.getElementById("myReconnectList");
  if (!myReconnectRequests.length) {
    list.innerHTML = `<div class="surface-card muted">No reconnect requests yet.</div>`;
    return;
  }
  list.innerHTML = "";
  myReconnectRequests.forEach((req) => {
    const card = document.createElement("div");
    card.className = "surface-card row-between";
    const info = document.createElement("div");
    const title = document.createElement("strong");
    title.textContent = `#${req.code} (${req.status})`;
    const note = document.createElement("small");
    note.className = "block-muted";
    note.textContent = req.note;
    info.append(title, note);
    card.appendChild(info);

    if (req.status === "OPEN") {
      const closeBtn = document.createElement("button");
      closeBtn.className = "icon-btn-sm";
      closeBtn.textContent = "✕";
      closeBtn.onclick = async () => {
        await updateDoc(doc(db, "reconnect_requests", req.id), {
          status: "CLOSED",
          updatedAt: serverTimestamp(),
        });
      };
      card.appendChild(closeBtn);
    }
    list.appendChild(card);
  });
}

function renderIcebreakerModal() {
  const packChips = document.getElementById("packChips");
  packChips.innerHTML = "";
  Object.keys(ICEBREAKER_PACKS).forEach((pack) => {
    const b = document.createElement("button");
    b.className = `vibe-chip ${pack === activeIcebreakerPack ? "selected" : ""}`;
    b.textContent = pack;
    b.onclick = () => {
      activeIcebreakerPack = pack;
      renderIcebreakerModal();
    };
    packChips.appendChild(b);
  });

  const promptList = document.getElementById("promptCardsList");
  promptList.innerHTML = "";
  ICEBREAKER_PACKS[activeIcebreakerPack].forEach((prompt) => {
    const btn = document.createElement("button");
    btn.className = "list-card";
    if (activeIcebreakerPack === "Bangla") btn.classList.add("bn-font");
    btn.innerHTML = `<div class="list-card-body"><span></span></div><span>➤</span>`;
    btn.querySelector("span").textContent = prompt;
    btn.onclick = () => {
      document.getElementById("icebreakerModal").classList.add("hidden");
      if (activeRoomId && activeRoom?.status === "ACTIVE") {
        sendChatMessage(prompt, "ICEBREAKER");
      } else {
        startSearch();
      }
    };
    promptList.appendChild(btn);
  });

  const gamesPane = document.getElementById("gamesTabPane");
  gamesPane.innerHTML = "";
  Object.entries(MINI_GAMES).forEach(([key, game]) => {
    const btn = document.createElement("button");
    btn.className = "list-card";
    btn.innerHTML = `
      <div class="list-card-icon amber">${game.emoji}</div>
      <div class="list-card-body"><strong>${game.title}</strong><small>${game.subtitle}</small></div>
      <span class="mono-accent">Play</span>`;
    btn.onclick = async () => {
      document.getElementById("icebreakerModal").classList.add("hidden");
      if (activeRoomId && activeRoom?.status === "ACTIVE") {
        await updateDoc(doc(db, "rooms", activeRoomId), {
          activeGame: key,
          gamePromptIndex: 0,
          updatedAt: serverTimestamp(),
        });
        sendChatMessage(`${game.emoji} ${game.title}: ${game.prompts[0]}`, "GAME_PROMPT");
      } else {
        prefs.topic = "GAMES";
        saveLocalPrefs();
        syncLobbyControls();
        startSearch();
      }
    };
    gamesPane.appendChild(btn);
  });
}

function renderReportReasons() {
  const list = document.getElementById("reportReasonsList");
  list.innerHTML = "";
  REPORT_REASONS.forEach((r) => {
    const btn = document.createElement("button");
    btn.className = `choice-card ${selectedReportReason === r.id ? "selected" : ""}`;
    btn.textContent = r.label;
    btn.onclick = () => {
      selectedReportReason = r.id;
      renderReportReasons();
    };
    list.appendChild(btn);
  });
}

// --- Animated Dhaka Rain & Aura Wallpaper Canvas ---
function startWallpaperCanvas() {
  const canvas = document.getElementById("wallpaperCanvas");
  const ctx = canvas.getContext("2d");
  const drops = Array.from({ length: 34 }, (_, i) => ({
    x: (i * 37) % 100,
    y: (i * 53) % 100,
    len: 16 + (i % 4) * 8,
    speed: 0.25 + (i % 3) * 0.12,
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
      ctx.strokeStyle = "rgba(16, 185, 129, 0.16)";
      ctx.lineWidth = 1.5;
      for (const d of drops) {
        d.y = (d.y + d.speed) % 100;
        const px = (d.x / 100) * canvas.width;
        const py = (d.y / 100) * canvas.height;
        ctx.beginPath();
        ctx.moveTo(px, py);
        ctx.lineTo(px - 6, py + d.len);
        ctx.stroke();
      }
    } else if (prefs.wallpaper === "EMERALD_GLOW") {
      const g = ctx.createRadialGradient(
        canvas.width * 0.5, 120, 20,
        canvas.width * 0.5, 120, 460
      );
      g.addColorStop(0, "rgba(16, 185, 129, 0.14)");
      g.addColorStop(1, "transparent");
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, canvas.width, canvas.height);
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
}

// --- Wire DOM Events ---
document.getElementById("errorBanner").onclick = () => showError(null);
document.getElementById("brandHomeBtn").onclick = () => {
  if (activeTicketId) cancelSearch();
  else if (!activeRoomId) switchView("viewHome");
};

document.getElementById("themeToggleBtn").onclick = () => {
  prefs.darkMode = !prefs.darkMode;
  saveLocalPrefs();
  syncLobbyControls();
};
document.getElementById("settingsThemeBtn").onclick = () => {
  prefs.darkMode = !prefs.darkMode;
  saveLocalPrefs();
  syncLobbyControls();
};

document.getElementById("settingsBtn").onclick = () => switchView("viewSettings");
document.getElementById("settingsBackBtn").onclick = () => switchView("viewHome");

document.querySelectorAll("#regionOptions .choice-card").forEach((btn) => {
  btn.onclick = () => {
    prefs.region = btn.dataset.region;
    saveLocalPrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#languageOptions .choice-card").forEach((btn) => {
  btn.onclick = () => {
    prefs.language = btn.dataset.lang;
    saveLocalPrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#topicOptions .vibe-chip").forEach((btn) => {
  btn.onclick = () => {
    prefs.topic = btn.dataset.topic;
    saveLocalPrefs();
    syncLobbyControls();
  };
});

document.querySelectorAll("#wallpaperOptions .wallpaper-card").forEach((btn) => {
  btn.onclick = () => {
    prefs.wallpaper = btn.dataset.wp;
    saveLocalPrefs();
    syncLobbyControls();
  };
});

document.getElementById("startChatBtn").onclick = () => startSearch();
document.getElementById("cancelSearchBtn").onclick = () => cancelSearch();
document.getElementById("homeSignInBtn").onclick = () => triggerGoogleSignIn(null);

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

document.querySelectorAll("#icebreakerModal .tab-btn").forEach((btn) => {
  btn.onclick = () => {
    document.querySelectorAll("#icebreakerModal .tab-btn").forEach((t) => t.classList.remove("active"));
    btn.classList.add("active");
    const isIce = btn.dataset.tab === "icebreakers";
    document.getElementById("icebreakersTabPane").classList.toggle("hidden", !isIce);
    document.getElementById("gamesTabPane").classList.toggle("hidden", isIce);
  };
});

document.getElementById("openReconnectBtn").onclick = () => {
  if (!currentUser) triggerGoogleSignIn("OPEN_RECONNECT");
  else switchView("viewReconnect");
};
document.getElementById("reconnectBackBtn").onclick = () => switchView("viewHome");

document.getElementById("submitReconnectBtn").onclick = async () => {
  const code = normalizeCode(document.getElementById("reconnectCodeInput").value);
  const note = document.getElementById("reconnectNoteInput").value.trim() || "Hey! Hoping to continue our chat.";
  if (code.length !== 6) {
    showToast("Enter a valid 6-character Return Code");
    return;
  }
  if (!currentUser || !db) {
    triggerGoogleSignIn("OPEN_RECONNECT");
    return;
  }
  try {
    await setDoc(doc(collection(db, "reconnect_requests")), {
      senderId: currentUser.uid,
      code,
      note: note.slice(0, 200),
      status: "OPEN",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    document.getElementById("reconnectNoteInput").value = "";
    showToast(`Reconnect request sent for #${code}`);
  } catch (err) {
    showError(err.message);
  }
};

// Chat actions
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

  if (!activeRoomId || !currentUser || !db) return;
  const shouldType = val.trim().length > 0;
  if (shouldType && !lastTypingSent) {
    lastTypingSent = true;
    updateDoc(doc(db, "rooms", activeRoomId), { typingUid: currentUser.uid, updatedAt: serverTimestamp() }).catch(() => {});
  }
  clearTimeout(typingTimeout);
  if (shouldType) {
    typingTimeout = setTimeout(() => {
      lastTypingSent = false;
      updateDoc(doc(db, "rooms", activeRoomId), { typingUid: null, updatedAt: serverTimestamp() }).catch(() => {});
    }, 2600);
  }
});

document.getElementById("composerForm").addEventListener("submit", (e) => {
  e.preventDefault();
  const input = document.getElementById("messageInput");
  const text = input.value;
  if (!text.trim()) return;
  input.value = "";
  document.getElementById("piiWarningBox").classList.add("hidden");
  lastTypingSent = false;
  sendChatMessage(text, "TEXT");
});

document.querySelectorAll("#reactionStrip .react-chip").forEach((btn) => {
  btn.onclick = () => sendChatMessage(btn.dataset.emoji, "REACTION");
});

document.getElementById("leaveChatBtn").onclick = () => leaveOrNext(false);
document.getElementById("nextStrangerBtn").onclick = () => leaveOrNext(true);

document.getElementById("nextGamePromptBtn").onclick = async () => {
  if (!activeRoom || !activeRoomId) return;
  const game = MINI_GAMES[activeRoom.activeGame];
  if (!game) return;
  const nextIdx = (Number(activeRoom.gamePromptIndex || 0) + 1) % game.prompts.length;
  await updateDoc(doc(db, "rooms", activeRoomId), {
    activeGame: activeRoom.activeGame,
    gamePromptIndex: nextIdx,
    updatedAt: serverTimestamp(),
  });
  sendChatMessage(`${game.emoji} ${game.prompts[nextIdx]}`, "GAME_PROMPT");
};

document.getElementById("closeGameBannerBtn").onclick = async () => {
  if (!activeRoomId) return;
  await updateDoc(doc(db, "rooms", activeRoomId), {
    activeGame: "NONE",
    gamePromptIndex: 0,
    updatedAt: serverTimestamp(),
  });
};

// Ended actions
document.getElementById("copyReturnCodeBtn").onclick = () => {
  if (endedSummary?.returnCode) {
    navigator.clipboard.writeText(endedSummary.returnCode);
    showToast("Return Code copied");
  }
};
document.getElementById("endedNextBtn").onclick = () => startSearch();
document.getElementById("endedHomeBtn").onclick = () => switchView("viewHome");
document.getElementById("endedReconnectBtn").onclick = () => {
  if (endedSummary?.returnCode) {
    document.getElementById("reconnectCodeInput").value = endedSummary.returnCode;
  }
  switchView("viewReconnect");
};

// Report modal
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

document.getElementById("confirmReportBtn").onclick = async () => {
  document.getElementById("reportModal").classList.add("hidden");
  if (!currentUser || !db) return;
  const roomId = activeRoomId || endedSummary?.roomId || "unknown_room";
  const peerUid = (activeRoom?.participantUids || []).find((u) => u !== currentUser.uid) || endedSummary?.peerUid || null;
  const details = document.getElementById("reportDetailsInput").value.trim().slice(0, 400);
  const alsoBlock = document.getElementById("reportAlsoBlockCheck").checked;

  const payload = {
    reporterId: currentUser.uid,
    roomId,
    reason: selectedReportReason,
    details,
    createdAt: serverTimestamp(),
  };
  if (peerUid) payload.reportedUid = peerUid;

  try {
    await setDoc(doc(collection(db, "reports")), payload);
    showToast("Report submitted. Thank you for keeping Talk Stranges safe.");
    if (alsoBlock && peerUid) {
      const nextBlocked = Array.from(new Set([...blockedUids, peerUid])).slice(-100);
      await updateDoc(doc(db, "users", currentUser.uid), {
        blockedUids: nextBlocked,
        updatedAt: serverTimestamp(),
      });
      if (activeRoomId) leaveOrNext(true);
    }
  } catch (err) {
    showError(err.message);
  }
};

// Settings actions
document.getElementById("clearBlockedBtn").onclick = async () => {
  if (!currentUser || !db) return;
  await updateDoc(doc(db, "users", currentUser.uid), {
    blockedUids: [],
    updatedAt: serverTimestamp(),
  });
  showToast("Blocked list cleared");
};

document.getElementById("clearCodesBtn").onclick = () => {
  prefs.recentCodes = [];
  saveLocalPrefs();
  syncLobbyControls();
  showToast("Local Return Codes cleared");
};

document.getElementById("signOutBtn").onclick = async () => {
  stopAuthedStreams();
  if (auth) await fbSignOut(auth);
  switchView("viewHome");
  showToast("Signed out");
};

// Firebase API Config Modal
document.getElementById("apiConfigBtn").onclick = () => {
  const stored = JSON.parse(localStorage.getItem(STORAGE_FB_KEY) || "{}");
  if (stored.apiKey) document.getElementById("fbApiKeyInput").value = stored.apiKey;
  if (stored.projectId) document.getElementById("fbProjectIdInput").value = stored.projectId;
  if (stored.authDomain) document.getElementById("fbAuthDomainInput").value = stored.authDomain;
  if (stored.databaseId) document.getElementById("fbDatabaseIdInput").value = stored.databaseId;
  document.getElementById("apiModal").classList.remove("hidden");
};
document.getElementById("closeApiModalBtn").onclick = () =>
  document.getElementById("apiModal").classList.add("hidden");

document.getElementById("googleServicesFileInput").addEventListener("change", async (e) => {
  const file = e.target.files?.[0];
  if (!file) return;
  try {
    const json = JSON.parse(await file.text());
    const projectId = json?.project_info?.project_id || DEFAULT_PROJECT_ID;
    const apiKey = json?.client?.[0]?.api_key?.[0]?.current_key || "";
    if (!apiKey) throw new Error("No api_key found in google-services.json");
    document.getElementById("fbApiKeyInput").value = apiKey;
    document.getElementById("fbProjectIdInput").value = projectId;
    document.getElementById("fbAuthDomainInput").value = `${projectId}.firebaseapp.com`;
    showToast("Loaded config from google-services.json!");
  } catch (err) {
    showToast("Invalid google-services.json: " + err.message);
  }
});

document.getElementById("saveApiConfigBtn").onclick = () => {
  const apiKey = document.getElementById("fbApiKeyInput").value.trim();
  const projectId = document.getElementById("fbProjectIdInput").value.trim() || DEFAULT_PROJECT_ID;
  const authDomain = document.getElementById("fbAuthDomainInput").value.trim() || `${projectId}.firebaseapp.com`;
  const databaseId = document.getElementById("fbDatabaseIdInput").value.trim() || DEFAULT_DB_ID;

  if (!apiKey) {
    showToast("Please paste your Firebase Web API key or load google-services.json");
    return;
  }
  localStorage.setItem(STORAGE_FB_KEY, JSON.stringify({ apiKey, projectId, authDomain, databaseId }));
  document.getElementById("apiModal").classList.add("hidden");
  if (initFirebaseFromStoredConfig()) {
    showToast("Firebase API connected!");
    if (pendingAction) triggerGoogleSignIn(pendingAction);
  }
};

// Boot
syncLobbyControls();
startWallpaperCanvas();
if (!initFirebaseFromStoredConfig()) {
  autoDiscoverFirebaseConfig().then((ok) => {
    if (!ok) {
      document.getElementById("apiConfigBtn")?.classList.remove("hidden");
    }
  });
}
