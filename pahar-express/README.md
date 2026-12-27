# PAHAR EXPRESS — Mountain Bus LIVE

Original self-contained HTML5 mountain bus game. One file, no external assets,
no CDN, no ads, no login. Works offline, on GitHub Pages, or any static host:
just serve / open `index.html`.

## Routes
- 🌇 Sunset Hairpin — steep hairpins, sunset, medium
- 🌧 Rain Cliff — wet slippery cliff road, hard
- ❄ Snow Summit — snow + fog, steepest, expert

Reach the summit (lap end) for the finish banner, then endless continue.

## Controls (manual driving only — no autodrive)
- **W / ↑** accelerator. **Tap W** cycles cruise-throttle levels
  (0 → 38% → 62% → 86% → 100% → 0) so key-tap-only drivers (AI) can drive.
  Holding W also accelerates.
- **S / ↓** brake (also cancels cruise; holding brake prevents rollback)
- **A/D / ←/→** steering. Click/tap left or right side of screen to steer,
  tap middle for cruise level.
- **T** cruise level, **H** horn, **C** camera (chase/close/top),
  **P/Esc** pause, **Enter** start.
- Phone: on-screen steering + pedal buttons.
- Top bar: scene select, LIVE badge toggle, camera, horn, mute, pause,
  restart, fullscreen. Left panel: chat-vote scene buttons with vote counts.

## Features
Pseudo-3D curves/hills/hairpins, cliff drops, guard posts, pines, rocks,
signs, lamps, tunnels, bridges, parallax mountains; detailed coach bus
(reflections, passengers, taillight glow, exhaust, body roll, strain shake,
wheel-slip, rollback on steep grades); traffic to overtake with collision
slowdown; off-road slowdown; 6 scenes (morning/sunset/rain/night/snow/
sunrise) with wet-road reflection, rain/snow particles, stars, headlight
beam; Roman-Bangla commentary captions reacting to climbs, cliffs,
rollback, overtakes; synthesized WebAudio engine/wind/horn (starts on first
interaction, no copyrighted audio); speed/gear/altitude/distance HUD;
responsive 16:9, DPR capped at 1.5 for weak/no-GPU machines and phones.

## Deploy
- GitHub Pages: push `index.html` to a repo, enable Pages. Done.
- Any website: upload `index.html` as-is.
- Offline/local: open the file in a browser.

## Honest limits
Stylized canvas art, not realistic 3D. Visual quality is for the player to
judge; no 9/10 claim is made here.
