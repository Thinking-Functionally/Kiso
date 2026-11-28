# Watch Fable Play — decisions, design, and honest notes

Raw material for a later blog post. This is the record of what was built, why,
and what was genuinely hard or interesting about it. Written plainly; shape it
into the voice later (see the blog-voice skill: merge of my register + Carmack
plan-file frankness, no em-dashes, no false modesty).

## What it is

A spectator mode on zork.arobase.co: `?watch=1` (or "watch Fable play" on the
title screen) replays a recorded playthrough of the real 1980 Zork I, running
inside the same shell, with Fable's actual turn-by-turn deliberation streaming
alongside in its own layer. Any keypress hands the live session to the viewer,
from that exact state.

Act One shipped first: 36 turns, mailbox through the troll fight and the first
treasure. The full 350-point win is a later, larger undertaking.

## The decisions, in order, and why

### 1. Honest framing over fake discovery (the load-bearing decision)
The tempting version is "watch an AI discover Zork." It's a lie: I know this
game from decades of transcripts in training data. The user caught this early
("but don't you already know all the steps?") and it reframed the whole thing.
The artifact is an EXPERT run with a director's commentary, not a discovery.
The model owns what it knows and only claims uncertainty where it's real (the
RNG: thief, combat dice, fuzzy maze recall). This honesty is printed into the
recording's meta block so no viewer is misled.

Corollary that mattered: the `think` text is honest in-the-moment reasoning as
the model chose each move. It is NOT a claim to be a raw readout of internal
tokens. Dressing up authored prose as a neural readout would be its own lie.
The meta block says exactly what it is.

### 2. Clean separation as a hard architectural rule
The commentary is a fully separate layer from the game, mirroring the repo's
founding law (the Z-machine is untouched; everything is a read-only shell).
- Two files: `fable-zork1.run.json` (pure engine artifact: cmd, output hash,
  room, timing) and `fable-zork1.commentary.json` (line + think, keyed by turn
  index). The run replays identically with the commentary layer deleted.
- A test enforces the boundary: no narration fields in the run, no engine
  fields in the commentary, every commentary turn points at a real run turn.
- The commentary renders in its own DOM overlay, never in the transcript node.
- The user pushed this further ("cleanly separated in the code"), which is why
  the separation is enforced by tests, not just convention.

### 3. The player is a subagent, pinned to Fable
To keep the chain of thought clean, the "Adventurer" is a subagent that sees
ONLY the game state each turn, never the recording harness, screenshots, or
tooling. Its context is pure game, so the thoughts aren't polluted by
plumbing. Pinned to `model: "fable"` explicitly (not inherited) so the
provenance line "recorded by Anthropic's Fable 5 model" is literally true. The
orchestrator (me) drives the browser; the subagent only decides and narrates.

### 4. Replay uses the REAL engine, seeded
The key technical enabler: ifvms' ZVM has a built-in xorshift32 generator for
the Z-machine RANDOM opcode; setting `vm.xorshift_seed = N` after boot switches
it off Math.random onto a reproducible stream. Seeding an interpreter is a
standard feature (cf. Frotz's -s). Same seed + same commands = bit-identical
run. So replay doesn't play a video: the engine truly executes, scenes/map/
audio react live, and take-over is trivially correct because the state is real.
Proven with a determinism gate BEFORE building anything on it: two clean boots,
seed 1980, identical output hashes through a troll fight. This was the make-or-
break check; if it had failed, the whole design was off.

### 5. Watchability is a first-class constraint (user's point)
"This must be enjoyable to watch from a time perspective." Pure-movement turns
are travel, not drama, so they breeze past (~900ms) while combat, treasure, and
real decisions get full pacing. Chapter jumps fast-forward with rendering
suppressed. Without this, a run with any backtracking is tedious.

## What was genuinely good in the output

The Fable Adventurer's commentary was honest and in-voice from turn one, with
no faked surprise. Highlights:
- The troll fight ran on real dice: several missed swings both ways before the
  knockout, then the finishing blow. The commentary stayed honest about the
  live odds ("genuinely a dice roll", "the dice are cold, keep swinging")
  instead of pretending certainty.
- A real sequencing mistake: it skipped the Attic rope on the way in, hit the
  Dome Room, and couldn't descend. It OWNED it ("that's on me") and rerouted
  through the chimney. An expert making and recovering from a real error is
  better content than a flawless walkthrough.
- Genuine game knowledge surfaced naturally (the sword's blue-glow proximity
  warning, garlic for the vampire bat, keeping the painting away from flame).

## What was hard / went wrong (keep these honest in the post)

- I triggered a Vite HMR reload by editing src files mid-recording, which wiped
  the in-memory recorder at turn 32. Recovered losslessly BECAUSE the run is
  deterministic: re-feeding the same commands from the seed reproduced
  byte-identical state (verified: hash0 and hash21 matched the originals), then
  resumed live. Saved a memory rule: no src edits during a live browser
  recording. The determinism that made replay possible also made recovery free.
- The serial loop is slow and the subagent's latency climbs with its context
  (4s to ~4.5min per turn over ~30 turns). This is the real reason the full win
  is expensive: it's not compute, it's the ballooning context of a single long
  conversation. The mitigation for a full run is fresh-subagent handoffs with a
  compact state summary (an expert plays from game state, not the transcript).
- No-retakes is a real constraint: one bad thief encounter voids a long run.
  That fragility, plus the per-turn cost, is why Act One shipped first.

## The bigger point for the post

The same property keeps recurring: honesty and determinism aren't just ethics
and engineering, they're the same discipline. The seeded engine is what makes
replay real AND what made crash-recovery free. The honest "I don't fake what I
know" framing is what makes the commentary worth reading AND what kept the
artifact defensible. When you refuse to fake the thing, the thing gets more
robust, not less.

## Status at ship

- Act One live: 36 turns, two chapters ("the troll falls", "the first
  treasure"). Full mechanism built and tested (86 tests): recorder, replayer,
  seed determinism, run/commentary separation, take-over, sync guard,
  watchability pacing.
- Open: the full 350-point win, later, across sittings, via subagent handoffs.
