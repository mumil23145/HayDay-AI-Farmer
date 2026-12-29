# HayDay AI Farmer

An Android Hay Day assistant designed around **ChatGPT as the reasoning and vision model**. The Android app provides the live screen, chat interface, local skill memory, and user-authorized game gestures.

## Working foundations

- Kotlin Android app with a floating assistant and user-approved MediaProjection screen capture.
- Native **Sign in with ChatGPT** open-source OAuth flow. Eligible users can authorize ChatGPT plan usage without entering an API key or sharing a ChatGPT password. The app stores OAuth credentials encrypted with Android Keystore.
- Multimodal ChatGPT provider using the public Responses API. It sends a fresh screenshot with the user's message, streams until `response.completed`, and sets `store: false`.
- During an explicitly started teaching session, the app can send a compact current frame to ChatGPT at a throttled interval. Outside teaching, it sends a frame only when the user submits a message that needs AI interpretation.
- Local conversation context and a private, durable skill-memory store. A skill summary is saved only after the user explicitly confirms ChatGPT's explanation.
- A user-enabled Android Accessibility service that performs taps and swipes. It does not read window content. The user must enable the service in Android settings and separately arm game control from the floating assistant.
- Structured action proposals from ChatGPT use normalized screenshot coordinates. A local safety gate requires an explicit action request, an armed control bridge, a fresh frame, valid coordinates, a clear expected outcome, and at least 0.90 action confidence. Only one proposed gesture is dispatched per request.
- After a dispatched gesture, the app requests a fresh screenshot and asks ChatGPT to verify the expected outcome. An accepted Android gesture is not treated as a successful in-game action until the visual result is checked.
- Existing semantic skill-planning, demonstration-evidence, scene-mapping, and optional TFLite/annotation components remain in the repository. Manual annotation and YOLO training are optional legacy/research paths, not the required learning workflow.

## Important limitations

- The OAuth flow, provider, screenshot handoff, gesture bridge, and safety gates are implemented and build-tested, but **the complete live flow has not yet been validated on a physical Android device with the user's ChatGPT account and Hay Day running**. The user must complete sign-in and grant ChatGPT plan usage before AI requests can work.
- ChatGPT plan usage depends on account eligibility, consent, model availability, usage limits, and service/region availability. The app does not fall back to a paid API key. A model returned by the account may not support image input; if so, the request must fail visibly rather than pretending to understand the screen.
- The app uses a ChatGPT model through the user's authorized plan; it does not inherit this ChatGPT conversation's private memory or history automatically.
- Screen images are transmitted to OpenAI when the user asks for AI interpretation or while an explicitly started teaching session is being monitored. Requests set `store: false`; the app also keeps teaching frames and confirmed skill summaries in private local storage.
- AI-proposed gestures are not guaranteed to be correct. Keep control disarmed until ready to test, and verify every result. No multi-step unattended farming loop is enabled.
- The app does not currently include a validated local field detector or a trained Hay Day model. The previous TFLite path can run raw inference but is not the main reasoning system.

## First-use flow

1. Install and open the app.
2. Select **Connect ChatGPT plan** and complete authorization in the system browser. Approve the separate permission to use your ChatGPT plan.
3. Start screen observation and open Hay Day.
4. For teaching, type **راقبني** in the floating assistant and demonstrate the process. ChatGPT observes the live frames while the teaching session is active.
5. Ask **هل فهمتني؟**. Correct the explanation if needed. Say **نعم، احفظ المهارة** only when the summary is accurate.
6. To test a game action later, enable **HayDay AI Farmer game control** in Android Accessibility settings, return to the app, and arm game control from the floating assistant. Ask for one explicit action and inspect the verification result.

## Build and CI

GitHub Actions runs JVM unit tests and builds the debug APK. Download the `hayday-ai-farmer-debug` artifact from a successful workflow run.

## Privacy and safety

- OAuth tokens are encrypted with Android Keystore and are never written to source control or diagnostic logs.
- No VPS or developer API key is required for the ChatGPT plan path.
- Accessibility access is optional, separately enabled by the user, and disarmed by default and after service reconnection.
- Screen capture and screen transmission require the user's explicit actions. The user can stop observation at any time.
- Review the game's current terms before using automation; third-party automation may be restricted by the game operator.

See [docs/AGENT_ARCHITECTURE.md](docs/AGENT_ARCHITECTURE.md) for the detailed agent loop and safety design.
