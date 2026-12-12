# Stabilizer panel: ibis Paint X layout

Reference: ibis Paint X Stabilizer popup (screenshots supplied by the user).

- StabilizerPopover.kt rewritten: translucent grey rounded panel, "Stabilizer" / "Fade" captions, darker rounded
  cards, white-knob switches (blue when on), outlined Real Time | After control (white selected segment),
  thin blue sliders with a 22dp white thumb and round black -/+ buttons, readout aligned to the end of the track,
  Fade Shape drawn with the two taper glyphs, Start/End Length/Fade Shape dimmed until Force Fade is on.
- "Constant" is now 0..100 (OFF at 0, plain number like ibis). StabilizerState.level default 50;
  Start/End Length default 40%.
- EditorComposeShell.kt: STABILIZER no longer uses the generic titled card. It is a panel (77% width, 6dp from the
  right edge) hanging under the Stabilizer toolbar button with a caret, and no extra title bar (the doubled
  "Stabilizer" title is gone).
- MainActivity.kt: the app theme (AppUiNativeTheme) is no longer applied to this panel, so it keeps the ibis colours
  in every theme.
- All dimensions were measured from a 720px-wide (360dp) screenshot; tweak the dp constants at the top of
  StabilizerPopover.kt / the caret + panel width in EditorComposeShell.kt if you want it closer.

Not built or run (no Android SDK here).

## Fade Shape: Smooth / Linear
The two icons under Fade Shape are Smooth (curved taper, S-curve easing) and Linear (straight-line taper), as in ibis.
Before, the curved icon was wired to the linear ramp and the straight icon to the eased ramp (reversed), and the
values were named "pointed"/"flat". Now state.fadeShape is "smooth" (default) or "linear"; smooth -> brushFadeShape = 1
(smoothstep), linear -> 0. Old saved "flat" is read as linear.
