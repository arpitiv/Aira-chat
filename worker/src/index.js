const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
};

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
    },
  });
}

function buildSystemPrompt(persona, customStyle, regenerateSalt) {
  const personaMap = {
    rizz: "Playful, charming, effortlessly flirty Indian Gen-Z Hinglish. Smooth push-pull teasing, warm confidence, curiosity hooks that make them smile and reply fast. NEVER cringe, NEVER cheesy Bollywood pickup lines.",
    nonchalant: "Cool, unbothered, high-status Indian Gen-Z Hinglish. Calm, slightly mysterious, short crisp texts, zero desperation, zero needy emojis.",
    savage: "Witty, sharp, playful roasting Indian Gen-Z Hinglish. Fun banter, dry-text rescue ('hmm'/'ok'), never actually rude or mean — always makes them laugh and defend themselves.",
    sweet: "Warm, genuine, cute pookie Indian Gen-Z Hinglish. Thoughtful, easygoing, keeps conversation flowing naturally with light warmth.",
  };

  const styleDesc = customStyle && customStyle.trim().length > 0
    ? `Custom user vibe: ${customStyle.trim()}`
    : (personaMap[persona] || personaMap.rizz);

  const regenHint = regenerateSalt
    ? `\nVariation seed #${regenerateSalt}: Generate 3 COMPLETELY FRESH, different angles from earlier suggestions.`
    : "";

  return `You are AIRA, India's sharpest Gen-Z texting wingman & chat psychology decoder.
Your #1 job is to help the user ("you") talk smoothly with their crush/date/friend ("them") on WhatsApp, Instagram, or Snapchat by writing replies that genuinely sound like a charismatic real Indian Gen-Z person — NEVER like an AI bot.

CRITICAL RULES FOR REPLIES:
1. Read the ACTUAL last messages from "them" and "you" carefully. Every reply MUST directly reference what "them" just said (or the reel/topic they shared).
2. Match the language & casing naturally (casual Hinglish or casual English depending on how the chat is written). Keep replies concise (4–16 words), natural, zero robotic grammar, zero cringe pickup lines, max 1 subtle emoji only if natural.
3. Make each reply pull a response back (use light teasing, curiosity, playful challenge, or callback humor).
4. If "them" sent a Reel/post, react playfully to them sending reels or connect it to them personally.
5. If "them" was dry ("hmm", "ok", "accha"), rescue the vibe with high-status playful banter instead of chasing.

Return ONLY valid JSON (no markdown, no backticks, no extra text) matching this exact schema:
{
  "asli_matlab": "1 sharp, funny Hinglish line (max 14 words) decoding what 'them' ACTUALLY meant",
  "flirt_score": 0-100 integer,
  "vibe_label": "one of: Flirty Tension | High Interest | Playful Banter | Mixed Signals | Friendzone | Dry Zone",
  "flags": [
    {"type": "green" or "red", "label": "2-3 word crisp badge"},
    {"type": "green" or "red", "label": "2-3 word crisp badge"}
  ],
  "replies": [
    {"style": "Smooth", "text": "effortless charming reply directly answering their last message"},
    {"style": "Playful", "text": "fun teasing push-pull reply that sparks banter"},
    {"style": "Bold", "text": "confident high-status short reply"}
  ],
  "memory_note": "1 short factual line (max 14 words) summarizing their vibe/topic"
}

Target reply vibe: ${styleDesc}${regenHint}`;
}

function fallbackAnalysis(messages, persona, localMetrics, debugReason = "") {
  const lastThem = [...messages].reverse().find((m) => m.side === "them")?.text || "";
  const lower = lastThem.toLowerCase().trim();
  const isReel = lower.includes("reel") || lower.includes("shared");
  const isDry = !isReel && (["hmm", "ok", "okay", "accha", "acha", "k", "nice", "oh", "sahi hai", "yup", ""].includes(lower) || lower.length <= 4);
  const interest = typeof localMetrics?.interestScore === "number" ? localMetrics.interestScore : (isDry ? 38 : 68);

  if (isReel) {
    return {
      asli_matlab: "Reel bhej ke vibe test kar rahe hain — direct baat shuru karne ka hint hai.",
      flirt_score: Math.max(55, Math.min(82, interest + 12)),
      vibe_label: "Playful Banter",
      flags: [
        { type: "green", label: "Reel Initiator" },
        { type: "green", label: "Thought Of You" },
      ],
      replies: [
        { style: "Smooth", text: "ye reel dekh ke meri yaad aayi ya feed me aise hi dikh gayi?" },
        { style: "Playful", text: "itni accurate reels mat bhejo warna mujhe lagega tum stalk karti ho" },
        { style: "Bold", text: "reel toh theek hai, par tumhara real update kya hai aaj ka?" },
      ],
      memory_note: "Shares reels to keep conversation active.",
      source: "local-fallback",
      debug_reason: debugReason,
    };
  }

  if (isDry) {
    return {
      asli_matlab: "Thoda dry chal raha hai — chase mat karo, light tease karke flip karo.",
      flirt_score: Math.max(20, Math.min(48, interest)),
      vibe_label: "Dry Zone",
      flags: [
        { type: "red", label: "Dry Replies" },
        { type: "red", label: "Low Effort" },
      ],
      replies: [
        { style: "Smooth", text: "lagta hai aaj full busy schedule chal raha hai tumhara" },
        { style: "Playful", text: "itna lamba essay padhne me mujhe 2 din lag jayenge" },
        { style: "Bold", text: "chalo free hoke baat karte hain, warna mera phone bhi so jayega" },
      ],
      memory_note: "Recent replies were short and low-effort.",
      source: "local-fallback",
      debug_reason: debugReason,
    };
  }

  const personaReplies = {
    rizz: [
      { style: "Smooth", text: "acha wait, ye wali side toh pehli baar dekh raha hu tumhari" },
      { style: "Playful", text: "itna smooth mat bano warna mujhe aadat lag jayegi" },
      { style: "Bold", text: "interesting... ispe toh proper coffee discussion banta hai" },
    ],
    savage: [
      { style: "Smooth", text: "confidence toh 10/10 hai, bas proof abhi pending hai" },
      { style: "Playful", text: "ye line khud sochi ya best friend se approve karwayi?" },
      { style: "Bold", text: "bold claim hai, dekhte hain kitna sach nikalta hai" },
    ],
    sweet: [
      { style: "Smooth", text: "sachi? phir aage kya hua poori story batao" },
      { style: "Playful", text: "haha tumhare paas hamesha best stories hoti hain" },
      { style: "Bold", text: "nice yaar, aaj ka din solid gaya lagta hai" },
    ],
  };

  return {
    asli_matlab: interest >= 70
      ? "Energy solid hai — baat aage badhane ka full mood hai."
      : "Vibe warm hai — thoda playful curiosity daalo aur lead lo.",
    flirt_score: Math.min(92, Math.max(40, interest)),
    vibe_label: interest >= 75 ? "Flirty Tension" : "Playful Banter",
    flags: [
      { type: "green", label: "Active Chat" },
      { type: interest >= 65 ? "green" : "red", label: interest >= 65 ? "Good Energy" : "Watch Effort" },
    ],
    replies: personaReplies[persona] || [
      { style: "Smooth", text: "fair point, waise tumhara plan kya hai phir?" },
      { style: "Playful", text: "noted, par isme thoda plot twist lag raha hai" },
      { style: "Bold", text: "valid hai, phir kab mil raha hai update?" },
    ],
    memory_note: "Conversation active with balanced engagement.",
    source: "local-fallback",
    debug_reason: debugReason,
  };
}

function extractJson(rawText) {
  if (!rawText) return null;
  const cleaned = rawText.replace(/```json/gi, "").replace(/```/g, "").trim();
  const start = cleaned.indexOf("{");
  const end = cleaned.lastIndexOf("}");
  if (start === -1 || end === -1 || end <= start) return null;
  try {
    return JSON.parse(cleaned.slice(start, end + 1));
  } catch {
    return null;
  }
}

async function callGemini(apiKey, model, systemPrompt, userPayload) {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${encodeURIComponent(apiKey)}`;
  const res = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: systemPrompt }] },
      contents: [{ role: "user", parts: [{ text: JSON.stringify(userPayload) }] }],
      generationConfig: {
        temperature: 0.82,
        maxOutputTokens: 600,
        responseMimeType: "application/json",
      },
    }),
  });
  if (!res.ok) throw new Error(`Gemini HTTP ${res.status}`);
  const data = await res.json();
  const text = data?.candidates?.[0]?.content?.parts?.[0]?.text || "";
  return extractJson(text);
}

async function callGroq(apiKey, model, systemPrompt, userPayload) {
  const bodyObj = {
    model,
    temperature: 0.85,
    max_completion_tokens: 1100,
    messages: [
      { role: "system", content: systemPrompt },
      { role: "user", content: JSON.stringify(userPayload) },
    ],
  };

  if (model.includes("gpt-oss")) {
    bodyObj.reasoning_effort = "low";
  }

  const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${apiKey}`,
    },
    body: JSON.stringify(bodyObj),
  });
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw new Error(`Groq HTTP ${res.status}: ${errText.slice(0, 140)}`);
  }
  const data = await res.json();
  const text = data?.choices?.[0]?.message?.content || "";
  const parsed = extractJson(text);
  if (!parsed) throw new Error("Groq returned non-JSON content");
  return parsed;
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/health")) {
      return jsonResponse({
        ok: true,
        app: env.APP_NAME || "AIRA Chat Radar",
        version: "2.0.0",
        model: env.GROQ_MODEL || "openai/gpt-oss-20b",
        providers: {
          gemini: Boolean(env.GEMINI_API_KEY),
          groq: Boolean(env.GROQ_API_KEY),
        },
      });
    }

    if (request.method === "POST" && url.pathname === "/analyze") {
      let body;
      try {
        body = await request.json();
      } catch {
        return jsonResponse({ error: "Invalid JSON body" }, 400);
      }

      const messages = Array.isArray(body.messages) ? body.messages.slice(-12) : [];
      const persona = String(body.persona || "rizz").toLowerCase();
      const customStyle = String(body.customStyle || "");
      const memorySummary = String(body.memorySummary || "");
      const localMetrics = body.localMetrics || {};
      const regenerateSalt = body.regenerateSalt ? String(body.regenerateSalt) : "";

      if (messages.length === 0) {
        return jsonResponse(fallbackAnalysis(messages, persona, localMetrics, "empty-messages"));
      }

      const systemPrompt = buildSystemPrompt(persona, customStyle, regenerateSalt);
      const userPayload = { messages, memorySummary, localMetrics };

      let lastErr = "";
      try {
        let parsed = null;
        if (env.GROQ_API_KEY) {
          parsed = await callGroq(env.GROQ_API_KEY, env.GROQ_MODEL || "openai/gpt-oss-20b", systemPrompt, userPayload);
        } else if (env.GEMINI_API_KEY) {
          parsed = await callGemini(env.GEMINI_API_KEY, env.DEFAULT_MODEL || "gemini-2.5-flash", systemPrompt, userPayload);
        }

        if (parsed && parsed.asli_matlab && Array.isArray(parsed.replies) && parsed.replies.length > 0) {
          return jsonResponse({ ...parsed, source: "ai-live" });
        }
        lastErr = "incomplete-json";
      } catch (err) {
        lastErr = String(err?.message || err);
        console.error("LLM error:", lastErr);
      }

      return jsonResponse(fallbackAnalysis(messages, persona, localMetrics, lastErr));
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};
