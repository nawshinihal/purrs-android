# Purrs for Android (v1.0.61)

A dedicated, distraction-free social space built strictly for feline companions and their humans. Purrs v1.0.61 introduces the isolated "No Humans" Feed tab, privacy-first on-device ML filtering, and a calm, matte interface with zero vanity metrics.

## For Users: Calm, Cat-Only & Private

**No Humans Feed (Separate from 1-on-1 Chat):** Browse a clean feed dedicated exclusively to cats without interrupting your direct messages.
**Privacy by Default:** Every photo is checked directly on your phone before uploading. If a person appears in the frame, it never leaves your device—you'll simply see *"No humans allowed — try another photo"*.
**Low-Dopamine Reactions:** No like-count wars.
**Zero-Toxicity Comments:** No free-text comment boxes. Respond in one tap using fixed curated presets.


**Early Community Badges:** Alpha waitlist members unlock *"Chief Biscuit Maker"* and *"Purr Architect"* profile badges.


## Design System: Flat Matte Aesthetic

Purrs avoids glossy gradients and visual noise in favor of a flat matte aesthetic inspired by classic messaging apps:

**Theme Modes:** Native Light and Dark themes with flat matte surfaces.
**Typography:** Clean, legible **Inter** font across feed cards, reactions, and presets.
**Structure:** Crisp **1dp hairline dividers** for lightweight separation without heavy drop shadows.


## For Developers: Technical Architecture

### Repository & Stack

**Client:** `purrs-android`
**Backend:** `2chonk`
**ML Pipeline:** On-device ML Kit face & body detection

### Pre-Upload Rejection Pipeline

To guarantee zero human images ever hit the backend, validation happens strictly client-side before any network request is constructed:

1. **Image Selection:** User selects a photo in the isolated **"No Humans" Feed** tab (decoupled from 1-on-1 chat).
2. **On-Device Inference:** ML Kit runs face and body detection locally on the device.
3. **Local Rejection Protocol:** If a human face or body is detected, the upload is aborted immediately with **zero bytes transmitted** to `2chonk`.
4. **Deterministic UI State:** The client surfaces a clear failed upload state: *"No humans allowed — try another photo"*.

### Interaction & Data Simplification

**Reaction Schema:** Posts accept only curated preset reactions.
**Static Comment Enum:** Free-text input is omitted in favor of fixed, tappable presets to eliminate spam, moderation overhead, and toxicity.


## Community & Contributing (v1.0.61 Alpha)

We are rolling out v1.0.61 Alpha in collaboration with developer communities across GitHub, Discord, Product Hunt, and Reddit (`r/androiddev`, `r/rust`).

**Test & Contribute:** Join **GitHub Discussions** to test the `2chonk` backend integration and local ML validation pipeline.
**Report Issues:** Use **GitHub Issues** and **Discord** for feedback on on-device ML inference battery efficiency, performance, and accessibility standards.
