# Charcoal brush rework (ibis Paint X look)

Old: 1.45x-wide hard-edged stroke + 64px per-pixel white noise texture ("TV static").
New: ~1.0x width, feathered edge, new tileable "Charcoal" texture (128px, blurred multi-scale noise + fine tooth, smoothstep so grain has real gaps).

Files: tools/BrushTextureEngine.kt (new "Charcoal" pattern), tools/BrushTool.kt (CHARCOAL params), MainActivity.kt (default texture + migrates saved "Noise" charcoal profiles).
Tuning knobs: weights/0.28-0.72 thresholds in BrushTextureEngine "Charcoal"; blur 0.07 and width 1.0 in BrushTool.
Not compiled here (no Gradle network) - run your normal build.
