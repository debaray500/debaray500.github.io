# PAHAR EXPRESS — Mountain Bus LIVE 3D (v2)

Real 3D WebGL (Three.js) mountain bus game. Heavy coach bus manually driven up
steep hairpin switchbacks — engine strain, rollback, cliff edges, chat-vote
scenes, Roman-Bangla commentary captions. Built for YouTube live with Bangla
commentary. No autodrive: steering is always manual.

v1 (2D pseudo-3D) was rejected by the user as cartoon; this v2 is a full 3D
scene: procedural terrain with snow caps, ribbon road with guardrails, ~650
instanced pines, rocks, lamps, chevron signs, detailed coach bus (clearcoat
paint, tinted glass, route board, plate, mirrors, rotating/steering wheels,
headlight spotlights, taillight glow, exhaust smoke), traffic, shadows, fog,
sky shader, rain/snow particles.

## Run / deploy
- Single file: `index.html` (46 KB). Needs internet once for the Three.js CDN
  (jsdelivr, three@0.160.0) — loading screen + error fallback included.
- GitHub Pages: copy `index.html` into the site repo folder (e.g.
  `pahar-express/index.html`) and push; or any static host. Opening the file
  locally also works in a modern browser with internet for the CDN.
- Not yet published — v1 is still live at debaray500.github.io/pahar-express/

## Controls (manual only)
- W / ↑ accelerator · S / ↓ brake (holds bus, cancels cruise)
- A D / ← → steering · click/tap left or right side of screen to steer
- Tap W repeatedly = cruise throttle levels 34% → 68% → 100% → off
  (driver-set throttle for AI key-tap driving; steering stays manual)
- H horn · C camera (chase/close/hood/top) · P pause
- Phone: touch steering + pedal buttons
- Chat-vote panel (right side): sunset / morning / rain / night / snow / sunrise

## Routes / scenes
Menu routes: Sunset Hairpin, Rain Cliff (slippery), Snow Summit (slippery).
Road: 2.14 km, 9 hairpin legs, max grade ~22%, summit finish + endless laps.
Full-throttle summit ≈ 91 s in physics simulation; low cruise throttle on the
steepest grade rolls back — that tension is intentional.

## Performance
Instanced trees/rocks/posts/lamps, DPR capped 1.5, 1024 shadow map,
auto quality drop (DPR 1 + shadows off) if fps < 27. Target: realme C53-class
phone and weak desktop. No copyrighted assets; all geometry/audio procedural
(WebAudio synthesized engine + horn).
