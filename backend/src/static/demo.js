(function () {
  "use strict";

  const state = {
    accessToken: localStorage.getItem("swara_access_token") || "",
    refreshToken: localStorage.getItem("swara_refresh_token") || "",
    language: "en-US",
    activeTab: "reminders",
    mode: "demo",
    aiConfigured: false,
    ownerLock: true,
    speakerVerified: true,
    voiceEnrolled: false,
    voiceLoop: true,
    initiatedByVoice: false,
    userStopped: false,
    ws: null,
    wsReady: false,
    recognition: null,
    listening: false,
    pendingBotEl: null,
    pendingBotText: "",
    items: { reminders: [], todos: [], notes: [], memories: [] },
  };

  const els = {
    stateBadge: document.getElementById("stateBadge"),
    healthBadge: document.getElementById("healthBadge"),
    aiKeyBadge: document.getElementById("aiKeyBadge"),
    wsBadge: document.getElementById("wsBadge"),
    keyBanner: document.getElementById("keyBanner"),
    ownerStatusChip: document.getElementById("ownerStatusChip"),
    ownerLockToggle: document.getElementById("ownerLockToggle"),
    speakerOwnerBtn: document.getElementById("speakerOwnerBtn"),
    speakerStrangerBtn: document.getElementById("speakerStrangerBtn"),
    enrollVoiceBtn: document.getElementById("enrollVoiceBtn"),
    voiceOrbWrap: document.getElementById("voiceOrbWrap"),
    voiceOrbBtn: document.getElementById("voiceOrbBtn"),
    orbIcon: document.getElementById("orbIcon"),
    orbStatusText: document.getElementById("orbStatusText"),
    voiceLoopToggle: document.getElementById("voiceLoopToggle"),
    stopSpeakBtn: document.getElementById("stopSpeakBtn"),
    toggleKeyboardBtn: document.getElementById("toggleKeyboardBtn"),
    composerBox: document.getElementById("composerBox"),
    authStatusText: document.getElementById("authStatusText"),
    authCard: document.getElementById("authCard"),
    authError: document.getElementById("authError"),
    messages: document.getElementById("messages"),
    promptInput: document.getElementById("promptInput"),
    sendBtn: document.getElementById("sendBtn"),
    micBtn: document.getElementById("micBtn"),
    voiceHint: document.getElementById("voiceHint"),
    ttsToggle: document.getElementById("ttsToggle"),
    tabContent: document.getElementById("tabContent"),
    quickAddTitle: document.getElementById("quickAddTitle"),
    quickAddBtn: document.getElementById("quickAddBtn"),
  };

  function setUiState(label, mode) {
    if (els.stateBadge) {
      els.stateBadge.textContent = label;
      els.stateBadge.className = "pill " + (mode === "error" || mode === "busy" ? "pill-warn" : "pill-ok");
    }
    if (els.voiceOrbWrap) {
      els.voiceOrbWrap.className = "orb-stage" + (mode ? " " + mode : "");
    }
    if (els.orbIcon && els.orbStatusText) {
      if (mode === "listening") {
        els.orbIcon.textContent = "🎙";
        els.orbStatusText.textContent = "Listening (" + state.language + ")… Speak now";
      } else if (mode === "thinking") {
        els.orbIcon.textContent = "✨";
        els.orbStatusText.textContent = "SWARA is thinking…";
      } else if (mode === "speaking") {
        els.orbIcon.textContent = "🔊";
        els.orbStatusText.textContent = "Speaking aloud… Tap Orb to Stop";
      } else if (mode === "locked") {
        els.orbIcon.textContent = "🔒";
        els.orbStatusText.textContent = "Locked — Verified Phone Owner Only";
      } else {
        els.orbIcon.textContent = "🎤";
        els.orbStatusText.textContent = state.ownerLock && !state.speakerVerified
          ? "Stranger Mode — Will Be Blocked by Owner Lock"
          : "Tap Orb & Speak — Phone Owner Only";
      }
    }
  }

  function updateOwnerUi() {
    if (els.speakerOwnerBtn) els.speakerOwnerBtn.classList.toggle("active", state.speakerVerified);
    if (els.speakerStrangerBtn) {
      els.speakerStrangerBtn.classList.add("stranger");
      els.speakerStrangerBtn.classList.toggle("active", !state.speakerVerified);
    }
    if (els.ownerStatusChip) {
      if (!state.ownerLock) {
        els.ownerStatusChip.textContent = "🔓 Owner Lock: Open";
        els.ownerStatusChip.className = "owner-chip owner-ok";
      } else if (!state.speakerVerified) {
        els.ownerStatusChip.textContent = "⛔ Unknown Speaker (Blocked)";
        els.ownerStatusChip.className = "owner-chip owner-locked";
      } else if (state.voiceEnrolled) {
        els.ownerStatusChip.textContent = "🔒 Owner Voice Enrolled & Verified";
        els.ownerStatusChip.className = "owner-chip owner-ok";
      } else {
        els.ownerStatusChip.textContent = "🔒 Owner Lock: Active";
        els.ownerStatusChip.className = "owner-chip owner-ok";
      }
    }
    setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
  }

  function stopSpeaking(userInitiated) {
    if (userInitiated) {
      state.userStopped = true;
      state.initiatedByVoice = false;
    }
    if ("speechSynthesis" in window) {
      try { window.speechSynthesis.cancel(); } catch {}
    }
    if (els.stopSpeakBtn) els.stopSpeakBtn.classList.add("hidden");
    if (!state.listening) {
      setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
    }
  }

  function authHeaders() {
    return {
      "Content-Type": "application/json",
      Authorization: "Bearer " + state.accessToken,
    };
  }

  async function apiFetch(url, options) {
    const opts = options || {};
    opts.headers = Object.assign({}, authHeaders(), opts.headers || {});
    let res = await fetch(url, opts);
    if (res.status === 401 && state.refreshToken) {
      const ok = await refreshAccessToken();
      if (ok) {
        opts.headers.Authorization = "Bearer " + state.accessToken;
        res = await fetch(url, opts);
      }
    }
    return res;
  }

  async function checkHealth() {
    try {
      const res = await fetch("/api/v1/health");
      const data = await res.json();
      state.mode = data.mode || "demo";
      state.aiConfigured = Boolean(data.ai_provider_configured);

      els.healthBadge.textContent = "Backend: Healthy (" + state.mode + ")";
      els.healthBadge.className = "pill pill-ok";

      if (state.aiConfigured) {
        els.aiKeyBadge.textContent = "GEMINI_API_KEY: Configured";
        els.aiKeyBadge.className = "pill pill-ok";
        els.keyBanner.classList.add("hidden");
      } else {
        els.aiKeyBadge.textContent = "GEMINI_API_KEY: Not Set (Demo Fallback)";
        els.aiKeyBadge.className = "pill pill-warn";
        els.keyBanner.textContent =
          "Demo Mode: No external GEMINI_API_KEY configured. Voice reminders, Kanglish code-switching, reminder updates, notes, tasks, offline translations, and owner-lock work locally; open-ended LLM Q&A reports 'key not set'.";
        els.keyBanner.classList.remove("hidden");
      }
    } catch {
      els.healthBadge.textContent = "Backend Unreachable";
      els.healthBadge.className = "pill pill-warn";
    }
  }

  async function startDemoSession() {
    els.authError.textContent = "";
    try {
      const res = await fetch("/api/v1/auth/demo-session", { method: "POST" });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        els.authStatusText.textContent = err.detail || "Sign in required";
        return false;
      }
      const data = await res.json();
      saveTokens(data.access_token, data.refresh_token, "Demo Phone Owner (evaluator@example.com)");
      return true;
    } catch {
      els.authStatusText.textContent = "Could not connect to auth server";
      return false;
    }
  }

  async function checkVoiceIdentityStatus() {
    if (!state.accessToken) return;
    try {
      const res = await apiFetch("/api/v1/voice-identity/status");
      if (res.ok) {
        const d = await res.json();
        state.voiceEnrolled = d.status === "ENROLLED";
        if (state.voiceEnrolled && els.enrollVoiceBtn) {
          els.enrollVoiceBtn.textContent = "Owner Voice Enrolled ✓";
        }
        updateOwnerUi();
      }
    } catch {}
  }

  function makeDemoPcmBase64(freqHz) {
    const sampleRate = 16000;
    const samples = 36000; // 2.25s (>= 2000ms required)
    const buf = new ArrayBuffer(samples * 2);
    const view = new DataView(buf);
    for (let i = 0; i < samples; i++) {
      const val = Math.round(4000 * Math.sin((2 * Math.PI * freqHz * i) / sampleRate));
      view.setInt16(i * 2, val, true);
    }
    const bytes = new Uint8Array(buf);
    let bin = "";
    for (let i = 0; i < bytes.length; i += 0x8000) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
    }
    return btoa(bin);
  }

  async function enrollDemoOwnerVoice() {
    if (!state.accessToken) await startDemoSession();
    els.voiceHint.textContent = "Enrolling encrypted phone owner voiceprint via /api/v1/voice-identity...";
    try {
      let res = await apiFetch("/api/v1/voice-identity/enroll/start", {
        method: "POST",
        body: JSON.stringify({ provider: "android_default", consent_given: true }),
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        if ((err.detail || "").includes("already enrolled")) {
          state.voiceEnrolled = true;
          updateOwnerUi();
          els.voiceHint.textContent = "Owner voiceprint already enrolled and Fernet-encrypted on backend.";
          return;
        }
        els.voiceHint.textContent = err.detail || "Could not start voice enrollment";
        return;
      }
      const startData = await res.json();
      const sampleB64 = makeDemoPcmBase64(220);
      for (let i = 0; i < 3; i++) {
        const sRes = await apiFetch("/api/v1/voice-identity/enroll/sample", {
          method: "POST",
          body: JSON.stringify({ session_id: startData.session_id, audio_base64: sampleB64 }),
        });
        if (!sRes.ok) throw new Error("Sample rejected");
      }
      const cRes = await apiFetch("/api/v1/voice-identity/enroll/complete", {
        method: "POST",
        body: JSON.stringify({ session_id: startData.session_id }),
      });
      if (!cRes.ok) throw new Error("Enrollment complete failed");
      state.voiceEnrolled = true;
      updateOwnerUi();
      els.enrollVoiceBtn.textContent = "Owner Voice Enrolled ✓";
      appendMessage("assistant", "Owner voiceprint enrolled and encrypted. Only the verified phone owner can talk with SWARA AI.");
      speakText("Owner voiceprint enrolled. Only the phone owner can talk with Swara A I.", "en-US", false);
    } catch (e) {
      els.voiceHint.textContent = "Enrollment check failed: " + (e.message || "error");
    }
  }

  async function refreshAccessToken() {
    try {
      const res = await fetch("/api/v1/auth/refresh", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refresh_token: state.refreshToken }),
      });
      if (!res.ok) return false;
      const data = await res.json();
      saveTokens(data.access_token, data.refresh_token);
      return true;
    } catch {
      return false;
    }
  }

  function saveTokens(access, refresh, label) {
    state.accessToken = access || "";
    state.refreshToken = refresh || "";
    localStorage.setItem("swara_access_token", state.accessToken);
    localStorage.setItem("swara_refresh_token", state.refreshToken);
    if (label) {
      els.authStatusText.textContent = "Signed in: " + label;
    }
    connectWebSocket();
    refreshWorkspace();
    checkVoiceIdentityStatus();
  }

  function connectWebSocket() {
    if (!state.accessToken) return;
    if (state.ws) {
      try { state.ws.close(); } catch {}
    }
    const proto = window.location.protocol === "https:" ? "wss:" : "ws:";
    const wsUrl = proto + "//" + window.location.host + "/api/v1/chat/ws/stream?token=" + encodeURIComponent(state.accessToken);
    const ws = new WebSocket(wsUrl);
    state.ws = ws;

    ws.onopen = function () {
      state.wsReady = true;
      els.wsBadge.textContent = "WS: Connected";
      els.wsBadge.className = "pill pill-ok";
    };

    ws.onclose = function () {
      state.wsReady = false;
      els.wsBadge.textContent = "WS: HTTP Fallback";
      els.wsBadge.className = "pill pill-muted";
    };

    ws.onmessage = function (ev) {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.event === "action_result" && state.pendingBotEl) {
          const badge = document.createElement("div");
          badge.className = "msg-badge";
          badge.textContent = msg.intent === "OWNER_VOICE_LOCKED" ? "🔒 OWNER VOICE LOCKED" : "Action: " + (msg.intent || "DONE");
          state.pendingBotEl.prepend(badge);
          if (msg.intent === "OWNER_VOICE_LOCKED") {
            setUiState("Locked", "locked");
          } else {
            refreshWorkspace();
          }
        } else if (msg.token !== undefined && state.pendingBotEl) {
          state.pendingBotText += msg.token;
          setBotText(state.pendingBotEl, state.pendingBotText);
        } else if (msg.event === "turn_complete") {
          const spokenLang = msg.language || state.language;
          const locked = msg.intent === "OWNER_VOICE_LOCKED";
          speakText(state.pendingBotText, spokenLang, !locked && state.initiatedByVoice);
          state.pendingBotEl = null;
          state.pendingBotText = "";
        } else if (msg.error && state.pendingBotEl) {
          setUiState("Error", "error");
          setBotText(state.pendingBotEl, msg.error);
          state.pendingBotEl = null;
        }
      } catch {}
    };
  }

  function setBotText(container, text) {
    let body = container.querySelector(".msg-body");
    if (!body) {
      body = document.createElement("div");
      body.className = "msg-body";
      container.appendChild(body);
    }
    body.textContent = text;
    els.messages.scrollTop = els.messages.scrollHeight;
  }

  function appendMessage(role, text, badgeText) {
    const div = document.createElement("div");
    div.className = "msg " + (role === "user" ? "msg-user" : "msg-bot");
    if (badgeText) {
      const b = document.createElement("div");
      b.className = "msg-badge";
      b.textContent = badgeText;
      div.appendChild(b);
    }
    const body = document.createElement("div");
    body.className = "msg-body";
    body.textContent = text;
    div.appendChild(body);
    els.messages.appendChild(div);
    els.messages.scrollTop = els.messages.scrollHeight;
    return div;
  }

  async function sendMessage(text, fromVoice) {
    const clean = (text || "").trim();
    if (!clean) return;
    if (!state.accessToken) await startDemoSession();

    if (/^(stop|pause|quiet|ರದ್ದು|ರುಕೋ|நிறுத்து)$/i.test(clean)) {
      stopSpeaking(true);
      appendMessage("assistant", "Stopped.");
      return;
    }

    stopSpeaking(false);
    state.userStopped = false;
    state.initiatedByVoice = Boolean(fromVoice);

    appendMessage("user", clean);
    els.promptInput.value = "";
    setUiState("Thinking...", "thinking");

    const botEl = appendMessage("assistant", "...");
    state.pendingBotEl = botEl;
    state.pendingBotText = "";

    const payload = {
      text: clean,
      preferred_language: state.language,
      auto_detect: true,
      include_personal_context: true,
      timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Kolkata",
      owner_only_lock: state.ownerLock,
      speaker_verified: state.speakerVerified,
    };

    if (state.ws && state.wsReady) {
      state.ws.send(JSON.stringify(payload));
      return;
    }

    try {
      const res = await apiFetch("/api/v1/chat/message", {
        method: "POST",
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) {
        setUiState("Error", "error");
        setBotText(botEl, data.detail || "Request failed");
      } else {
        if (data.action) {
          const b = document.createElement("div");
          b.className = "msg-badge";
          b.textContent = data.intent === "OWNER_VOICE_LOCKED" ? "🔒 OWNER VOICE LOCKED" : "Action: " + data.intent;
          botEl.prepend(b);
          if (data.intent !== "OWNER_VOICE_LOCKED") refreshWorkspace();
        }
        setBotText(botEl, data.reply || "");
        const allowAutoListen = data.intent !== "OWNER_VOICE_LOCKED" && Boolean(fromVoice);
        speakText(data.reply || "", data.language || state.language, allowAutoListen);
      }
    } catch {
      setUiState("Error", "error");
      setBotText(botEl, "Network error calling backend.");
    } finally {
      state.pendingBotEl = null;
    }
  }

  function speakText(text, lang, autoListenAfter) {
    if (!els.ttsToggle.checked || !text || !("speechSynthesis" in window)) {
      setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
      return;
    }
    try {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.lang = lang || state.language;
      u.onstart = function () {
        setUiState("Speaking...", "speaking");
        if (els.stopSpeakBtn) els.stopSpeakBtn.classList.remove("hidden");
      };
      u.onend = function () {
        if (els.stopSpeakBtn) els.stopSpeakBtn.classList.add("hidden");
        setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
        if (autoListenAfter && state.voiceLoop && !state.userStopped && state.recognition) {
          setTimeout(function () {
            if (!state.listening && !state.userStopped && state.voiceLoop) {
              try {
                state.recognition.lang = state.language;
                state.recognition.start();
              } catch {}
            }
          }, 450);
        }
      };
      u.onerror = function () {
        if (els.stopSpeakBtn) els.stopSpeakBtn.classList.add("hidden");
        setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
      };
      window.speechSynthesis.speak(u);
    } catch {
      setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
    }
  }

  function startOrInterruptOrb() {
    if ("speechSynthesis" in window && window.speechSynthesis.speaking) {
      stopSpeaking(true);
      return;
    }
    if (!state.recognition) {
      els.voiceHint.textContent = "Mic recognition unavailable in this browser — click a voice chip below or open in Chrome/Edge / Android app.";
      return;
    }
    if (state.listening) {
      state.userStopped = true;
      state.recognition.stop();
    } else {
      state.userStopped = false;
      state.recognition.lang = state.language;
      try { state.recognition.start(); } catch {}
    }
  }

  function setupSpeechInput() {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) {
      els.voiceHint.textContent = "Use Chrome/Edge for live mic, or click any voice command chip below / test in Android Studio.";
      if (els.micBtn) {
        els.micBtn.addEventListener("click", startOrInterruptOrb);
      }
      return;
    }

    const rec = new SR();
    rec.interimResults = true;
    rec.maxAlternatives = 1;
    state.recognition = rec;

    rec.onstart = function () {
      stopSpeaking(false);
      state.listening = true;
      setUiState("Listening...", "listening");
      if (els.micBtn) {
        els.micBtn.classList.add("listening");
        els.micBtn.textContent = "⏹ Stop";
      }
      els.voiceHint.textContent = "Listening (" + state.language + ")...";
    };

    rec.onresult = function (event) {
      let transcript = "";
      for (let i = event.resultIndex; i < event.results.length; i++) {
        transcript += event.results[i][0].transcript;
      }
      els.orbStatusText.textContent = '"' + transcript + '"';
      els.promptInput.value = transcript;
      if (event.results[event.results.length - 1].isFinal && transcript.trim()) {
        rec.stop();
        sendMessage(transcript, true);
      }
    };

    rec.onerror = function (ev) {
      setUiState("Error", "error");
      els.voiceHint.textContent = "Could not hear clearly (" + ev.error + ") — tap the Orb to retry.";
      resetMicBtn();
    };

    rec.onend = function () {
      resetMicBtn();
    };

    if (els.micBtn) {
      els.micBtn.addEventListener("click", startOrInterruptOrb);
    }
  }

  function resetMicBtn() {
    state.listening = false;
    if (els.micBtn) {
      els.micBtn.classList.remove("listening");
      els.micBtn.textContent = "🎤 Speak";
    }
    if (els.stateBadge && els.stateBadge.textContent === "Listening...") {
      setUiState("Ready", state.ownerLock && !state.speakerVerified ? "locked" : "");
    }
  }

  async function refreshWorkspace() {
    if (!state.accessToken) return;
    try {
      const [remRes, todoRes, noteRes, memRes] = await Promise.all([
        apiFetch("/api/v1/productivity/reminders"),
        apiFetch("/api/v1/productivity/todos"),
        apiFetch("/api/v1/productivity/notes"),
        apiFetch("/api/v1/memories/?limit=20&page=1"),
      ]);
      if (remRes.ok) state.items.reminders = await remRes.json();
      if (todoRes.ok) state.items.todos = await todoRes.json();
      if (noteRes.ok) state.items.notes = await noteRes.json();
      if (memRes.ok) {
        const mj = await memRes.json();
        state.items.memories = mj.memories || [];
      }
      document.getElementById("countReminders").textContent = state.items.reminders.length;
      document.getElementById("countTodos").textContent = state.items.todos.length;
      document.getElementById("countNotes").textContent = state.items.notes.length;
      document.getElementById("countMemories").textContent = state.items.memories.length;
      renderTab();
    } catch {}
  }

  function renderTab() {
    els.tabContent.innerHTML = "";
    const list = state.items[state.activeTab] || [];
    if (!list.length) {
      const empty = document.createElement("div");
      empty.className = "voice-hint";
      empty.textContent = "No items yet. Speak into the Orb or use Quick Add below.";
      els.tabContent.appendChild(empty);
      return;
    }

    list.forEach(function (item) {
      const card = document.createElement("div");
      card.className = "item-card";

      const main = document.createElement("div");
      main.className = "item-main";
      const title = document.createElement("div");
      title.className = "item-title" + (item.is_completed ? " done" : "");

      const meta = document.createElement("div");
      meta.className = "item-meta";

      if (state.activeTab === "reminders") {
        title.textContent = item.title;
        meta.textContent = new Date(item.trigger_at).toLocaleString() + " • " + item.status;
      } else if (state.activeTab === "todos") {
        title.textContent = item.task;
        meta.textContent = item.is_completed ? "Completed" : "Pending";
      } else if (state.activeTab === "notes") {
        title.textContent = item.title;
        meta.textContent = item.content;
      } else {
        title.textContent = item.content;
        meta.textContent = item.type + " • " + item.source;
      }

      main.appendChild(title);
      main.appendChild(meta);
      card.appendChild(main);

      const actions = document.createElement("div");
      actions.className = "item-actions";

      if (state.activeTab === "reminders" || state.activeTab === "todos") {
        const doneBtn = document.createElement("button");
        doneBtn.className = "btn btn-ghost btn-sm";
        doneBtn.textContent = item.is_completed ? "Undo" : "Done";
        doneBtn.onclick = async function () {
          const ep = state.activeTab === "reminders" ? "/api/v1/productivity/reminders/" : "/api/v1/productivity/todos/";
          await apiFetch(ep + item.id, {
            method: "PATCH",
            body: JSON.stringify({ is_completed: !item.is_completed }),
          });
          refreshWorkspace();
        };
        actions.appendChild(doneBtn);
      }

      const delBtn = document.createElement("button");
      delBtn.className = "btn btn-ghost btn-sm";
      delBtn.textContent = "Delete";
      delBtn.onclick = async function () {
        const epMap = {
          reminders: "/api/v1/productivity/reminders/",
          todos: "/api/v1/productivity/todos/",
          notes: "/api/v1/productivity/notes/",
          memories: "/api/v1/memories/",
        };
        await apiFetch(epMap[state.activeTab] + item.id, { method: "DELETE" });
        refreshWorkspace();
      };
      actions.appendChild(delBtn);

      card.appendChild(actions);
      els.tabContent.appendChild(card);
    });
  }

  async function quickAddItem() {
    const val = els.quickAddTitle.value.trim();
    if (!val) return;
    if (!state.accessToken) await startDemoSession();

    if (state.activeTab === "reminders") {
      const trig = new Date(Date.now() + 15 * 60000).toISOString();
      await apiFetch("/api/v1/productivity/reminders", {
        method: "POST",
        body: JSON.stringify({ title: val, trigger_at: trig, timezone: "Asia/Kolkata", language: state.language }),
      });
    } else if (state.activeTab === "todos") {
      await apiFetch("/api/v1/productivity/todos", {
        method: "POST",
        body: JSON.stringify({ task: val, language: state.language }),
      });
    } else if (state.activeTab === "notes") {
      await apiFetch("/api/v1/productivity/notes", {
        method: "POST",
        body: JSON.stringify({ title: val, content: val, language: state.language }),
      });
    } else {
      await apiFetch("/api/v1/memories/", {
        method: "POST",
        body: JSON.stringify({ content: val, memory_type: "PREFERENCE" }),
      });
    }
    els.quickAddTitle.value = "";
    refreshWorkspace();
  }

  function wireEvents() {
    els.voiceOrbBtn.addEventListener("click", startOrInterruptOrb);

    els.ownerLockToggle.addEventListener("change", function () {
      state.ownerLock = els.ownerLockToggle.checked;
      updateOwnerUi();
    });
    els.voiceLoopToggle.addEventListener("change", function () {
      state.voiceLoop = els.voiceLoopToggle.checked;
    });
    els.speakerOwnerBtn.addEventListener("click", function () {
      state.speakerVerified = true;
      updateOwnerUi();
    });
    els.speakerStrangerBtn.addEventListener("click", function () {
      state.speakerVerified = false;
      updateOwnerUi();
    });
    els.enrollVoiceBtn.addEventListener("click", enrollDemoOwnerVoice);

    els.toggleKeyboardBtn.addEventListener("click", function () {
      els.composerBox.classList.toggle("hidden");
      if (!els.composerBox.classList.contains("hidden")) {
        els.promptInput.focus();
      }
    });

    document.querySelectorAll(".lang-btn").forEach(function (btn) {
      btn.addEventListener("click", function () {
        document.querySelectorAll(".lang-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
        state.language = btn.dataset.lang;
        if (state.listening) {
          setUiState("Listening...", "listening");
        }
      });
    });

    document.querySelectorAll(".chip").forEach(function (chip) {
      chip.addEventListener("click", function () {
        if (chip.dataset.lang) {
          state.language = chip.dataset.lang;
          document.querySelectorAll(".lang-btn").forEach((b) => {
            b.classList.toggle("active", b.dataset.lang === state.language);
          });
        }
        sendMessage(chip.dataset.prompt, false);
      });
    });

    document.querySelectorAll(".tab-btn").forEach(function (tab) {
      tab.addEventListener("click", function () {
        document.querySelectorAll(".tab-btn").forEach((t) => t.classList.remove("active"));
        tab.classList.add("active");
        state.activeTab = tab.dataset.tab;
        renderTab();
      });
    });

    els.sendBtn.addEventListener("click", () => sendMessage(els.promptInput.value, false));
    els.promptInput.addEventListener("keydown", function (e) {
      if (e.key === "Enter") sendMessage(els.promptInput.value, false);
    });
    els.quickAddBtn.addEventListener("click", quickAddItem);
    els.stopSpeakBtn.addEventListener("click", () => stopSpeaking(true));
    document.getElementById("demoBtn").addEventListener("click", startDemoSession);

    document.getElementById("toggleAuthModalBtn").addEventListener("click", function () {
      els.authCard.classList.toggle("hidden");
    });
    document.getElementById("closeAuthBtn").addEventListener("click", function () {
      els.authCard.classList.add("hidden");
    });

    document.getElementById("loginBtn").addEventListener("click", async function () {
      const email = document.getElementById("authEmail").value.trim();
      const pw = document.getElementById("authPassword").value;
      els.authError.textContent = "";
      const body = new URLSearchParams({ username: email, password: pw });
      const res = await fetch("/api/v1/auth/login/access-token", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body,
      });
      const data = await res.json();
      if (!res.ok) {
        els.authError.textContent = data.detail || "Login failed";
        return;
      }
      saveTokens(data.access_token, data.refresh_token, email);
      els.authCard.classList.add("hidden");
    });

    document.getElementById("registerBtn").addEventListener("click", async function () {
      const name = document.getElementById("authName").value.trim();
      const email = document.getElementById("authEmail").value.trim();
      const pw = document.getElementById("authPassword").value;
      els.authError.textContent = "";
      const reg = await fetch("/api/v1/users/", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password: pw, full_name: name || email }),
      });
      if (!reg.ok) {
        const err = await reg.json().catch(() => ({}));
        els.authError.textContent = err.detail || "Registration failed";
        return;
      }
      const body = new URLSearchParams({ username: email, password: pw });
      const tok = await fetch("/api/v1/auth/login/access-token", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body,
      });
      const data = await tok.json();
      saveTokens(data.access_token, data.refresh_token, email);
      els.authCard.classList.add("hidden");
    });
  }

  async function init() {
    wireEvents();
    setupSpeechInput();
    updateOwnerUi();
    appendMessage(
      "assistant",
      "Tap the Voice Orb and speak to SWARA AI in Kannada, Hindi, Tamil, Telugu, Malayalam, or English. Owner-Only Voice Lock is active."
    );
    await checkHealth();
    if (!state.accessToken && state.mode === "demo") {
      await startDemoSession();
    } else if (state.accessToken) {
      els.authStatusText.textContent = "Session restored";
      connectWebSocket();
      refreshWorkspace();
      checkVoiceIdentityStatus();
    }
  }

  init();
})();
