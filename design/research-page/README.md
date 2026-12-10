# Research Journal page: design reference

The approved "Specimen Shelf" page for Field Research, as built and checked on WebGUI before WebGUI was removed. **Not shipped.** The
live page is the native Snobblemon GUI page `ascensionlib_research`, built in SnobbleGUIOverhaul from this reference.

- `research.html`, `research.css`, `research.js`: the layout, palette, motion and data handling. The page sends
  `ascension_research_ready` once open and draws the single `researchView` event (built by `ResearchView`) plus the sprites `ResearchWeb`
  sends. `close` closes it. It loaded the old shared `ui.js` (sizing, Calm button, `A.sprite`), which is gone, so it no longer runs on its own.
- `fonts/PixelifySans-latin.woff2` + `PixelifySans-OFL.txt`: the display font (SIL OFL 1.1). The Bench countdown uses Monocraft for steady digits.
- Icons: `art/icons/research_journal.png` and the serum icons.

Motion: the lid tips, a stream pours, each species' layer rises, the level ticks stamp on, the critter rides the surface and bobs, the tag
swings in; picking a jar makes it hop and pours the large jar again. Ambient bubbles, a wiggling "N TO GO!" badge, a blinking ready lamp,
capsule stripes and vial glints. Calm mode and reduced motion stop all of it; a hidden page pauses its loops.

See docs/FIELD-RESEARCH-DESIGN.md, "Research Journal".
