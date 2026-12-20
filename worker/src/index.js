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

function buildSystemPrompt(persona, customStyle) {
  const personaMap = {
    nonchalant: "Cool, unbothered, slightly mysterious Gen-Z Hinglish vibe. Low effort, high status, short crisp texts, no desperate emojis.",
    rizz: "Playful, charming, witty Gen-Z Hinglish flirty vibe. Smooth teasing, fun energy, never cringe or creepy.",
    savage: "Funny, sharp, roast-heavy Gen-Z Hinglish vibe for teasing friends or rescuing dry texts like 'hmm' or 'ok'.",
    sweet: "Warm, genuine, cute Hinglish vibe that keeps conversation flowing naturally.",
  };
  const styleDesc = customStyle && customStyle.trim().length > 0
    ? `Custom user style: ${customStyle.trim()}`
    : (personaMap[persona] || personaMap.nonchalant);

  return `You are AIRA, a sharp, funny, emotionally intelligent Gen-Z Hinglish chat analyst and texting wingman.
Analyze the recent anonymized chat messages (labeled "them" and "you"), local behavioral stats, and short contact memory.
Return ONLY valid JSON with this exact schema (no markdown fences, no extra prose):
{
  "asli_matlab": "1 short, witty Hinglish sentence (max 14 words) decoding what 'them' ACTUALLY meant by their last message",
  "flirt_score": 0-100 integer representing romantic/flirty tension,
  "vibe_label": "one of: Flirty Tension | High Interest | Mixed Signals | Friendzone | Dry Zone",
  "flags": [
    {"type": "green" or "red", "label": "2-4 word crisp badge"},
    {"type": "green" or "red", "label": "2-4 word crisp badge"}
  ],
  "replies": [
    {"style": "Primary", "text": "natural Hinglish reply matching requested style (max 18 words)"},
    {"style": "Playful", "text": "slightly teasing/fun Hinglish alternative (max 18 words)"},
    {"style": "Short", "text": "ultra-short effortless Hinglish reply (max 8 words)"}
  ],
  "memory_note": "1 short factual sentence (max 15 words) summarizing vibe/topic to remember locally"
}
Target reply style: ${styleDesc}
Keep Hinglish natural (Roman Hindi + English mix, like Indian college/Gen-Z text). Never sound robotic.`;
}

function fallbackAnalysis(messages, persona, localMetrics) {
  const lastThem = [...messages].reverse().find((m) => m.side === "them")?.text || "";
  const lower = lastThem.toLowerCase().trim();
  const isDry = ["hmm", "ok", "okay", "accha", "acha", "k", "nice", "oh", "sahi hai", "yup"].includes(lower) || lower.length <= 4;
  const interest = typeof localMetrics?.interestScore === "number" ? localMetrics.interestScore : (isDry ? 35 : 68);

  if (isDry) {
    return {
      asli_matlab: "Low effort reply — abhi phone side rakhne ka time hai.",
      flirt_score: Math.max(15, Math.min(45, interest - 10)),
      vibe_label: "Dry Zone",
      flags: [
        { type: "red", label: "Dry Replier" },
        { type: "red", label: "Low Energy" },
      ],
      replies: [
        { style: "Primary", text: "Itna lamba message padhne me thak gaya main" },
        { style: "Playful", text: "Lagta hai aaj battery 1% pe chal rahi hai" },
        { style: "Short", text: "Haha fair enough" },
      ],
      memory_note: "Recent replies were short and low-effort.",
      source: "local-fallback",
    };
  }

  const personaReplies = {
    rizz: [
      { style: "Primary", text: "Acha wait, ye toh kaafi interesting side hai tumhari" },
      { style: "Playful", text: "Itna mat impress karo warna aadat lag jayegi" },
      { style: "Short", text: "Smooth tha ye" },
    ],
    savage: [
      { style: "Primary", text: "Confidence toh full hai, bas logic thoda missing hai" },
      { style: "Playful", text: "Ye line Google se uthayi ya khud sochi?" },
      { style: "Short", text: "Bold claim hai" },
    ],
    sweet: [
      { style: "Primary", text: "Sachi? Phir aage kya hua batao na" },
      { style: "Playful", text: "Haha tumhare paas hamesha best stories hoti hain" },
      { style: "Short", text: "Aww nice yaar" },
    ],
  };

  return {
    asli_matlab: interest >= 70
      ? "Energy solid hai — baat aage badhane ka full mood hai."
      : "Thoda test kar rahe hain ki tum kitna effort daalte ho.",
    flirt_score: Math.min(92, Math.max(35, interest)),
    vibe_label: interest >= 75 ? "Flirty Tension" : "Mixed Signals",
    flags: [
      { type: "green", label: "Active Chat" },
      { type: interest >= 65 ? "green" : "red", label: interest >= 65 ? "Good Energy" : "Watch Effort" },
    ],
    replies: personaReplies[persona] || [
      { style: "Primary", text: "Fair point, waise tumhara plan kya hai phir?" },
      { style: "Playful", text: "Noted, dekhte hain kitna sach bol rahe ho" },
      { style: "Short", text: "Valid hai" },
    ],
    memory_note: "Conversation active with balanced engagement.",
    source: "local-fallback",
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
        temperature: 0.75,
        maxOutputTokens: 450,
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
  const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${apiKey}`,
    },
    body: JSON.stringify({
      model,
      temperature: 0.75,
      max_tokens: 450,
      response_format: { type: "json_object" },
      messages: [
        { role: "system", content: systemPrompt },
        { role: "user", content: JSON.stringify(userPayload) },
      ],
    }),
  });
  if (!res.ok) throw new Error(`Groq HTTP ${res.status}`);
  const data = await res.json();
  const text = data?.choices?.[0]?.message?.content || "";
  return extractJson(text);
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

      const messages = Array.isArray(body.messages) ? body.messages.slice(-10) : [];
      const persona = String(body.persona || "nonchalant").toLowerCase();
      const customStyle = String(body.customStyle || "");
      const memorySummary = String(body.memorySummary || "");
      const localMetrics = body.localMetrics || {};

      if (messages.length === 0) {
        return jsonResponse(fallbackAnalysis(messages, persona, localMetrics));
      }

      const systemPrompt = buildSystemPrompt(persona, customStyle);
      const userPayload = { messages, memorySummary, localMetrics };

      try {
        let parsed = null;
        if (env.GROQ_API_KEY) {
          parsed = await callGroq(env.GROQ_API_KEY, env.GROQ_MODEL || "openai/gpt-oss-20b", systemPrompt, userPayload);
        } else if (env.GEMINI_API_KEY) {
          parsed = await callGemini(env.GEMINI_API_KEY, env.DEFAULT_MODEL || "gemini-2.5-flash", systemPrompt, userPayload);
        }

        if (parsed && parsed.asli_matlab && Array.isArray(parsed.replies)) {
          return jsonResponse({ ...parsed, source: "ai-live" });
        }
      } catch (err) {
        console.error("LLM error:", err);
      }

      return jsonResponse(fallbackAnalysis(messages, persona, localMetrics));
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};
