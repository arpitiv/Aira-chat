# AIRA Chat Radar v1.0 (Standalone Android + Cloudflare Worker)

100% standalone Gen-Z Real-Time Chat Radar & Live Typing Wingman (`com.aira.radar`).
Zero Play Protect warnings — Play Store-clean architecture (`MediaProjection` + Offline ML Kit OCR + `InputMethodService` + Local SQLite Memory).

## Structure
- `worker/` — Cloudflare Worker (`aira-radar-api`) for Layer 2 AI (*"Asli Matlab"*, Flirt/Friendzone, Red/Green Flags, 3 Hinglish Persona Replies).
- `android/` — Native Kotlin Android app (`com.aira.radar`) with Cute Blinking-Eyes Floating Orb, 0-Delay 6-Signal Local Engine, AIRA Live-Typing Keyboard, Local Contact Memory, and 1-Tap IG Story Receipt Card.
- `.github/workflows/build-apk.yml` — Automatic APK build on every `git push` (no PC / Android Studio needed).

## Quick Deploy (Termux)
1. Deploy Worker:
   ```bash
   cd worker
   npx wrangler deploy
   npx wrangler secret put GEMINI_API_KEY
   ```
   *(You can also use `GROQ_API_KEY` instead of `GEMINI_API_KEY`.)*
2. Push to your new GitHub repo (`aira-radar`) — GitHub Actions automatically builds `AIRA-Radar-v1.0-debug.apk` in ~2-3 minutes under the **Actions** tab.
3. Install APK on phone, paste your Worker URL in AIRA Home screen, and toggle **Live Chat Radar** ON.
