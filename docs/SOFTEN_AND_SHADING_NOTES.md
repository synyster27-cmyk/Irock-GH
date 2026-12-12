# Soften tool, layer brushes, shade colours

**Soften** (tool bar, right after Smudge, droplet icon). Wipe over a shadow edge and only that spot blurs, so hard shading
melts into the colour below. It is a second mode of the Smudge tool: it shares Smudge's Size / Strength / Edge sliders (tap
Soften or Smudge again to hide/show them). Strength = how fast it blends per wipe; wipe twice for softer. Works on paint
layers and photo layers. One undo step per wipe. Engine: tools/SoftenTool.kt (premultiplied two-pass box blur, soft round mask).

**Brush follows the layer** (Auto Layer Setup layers only): selecting Line Art switches to Pro Pen 100%, Shading to Airbrush 35%
(soft, builds up), Color Hints to the hard Pen 100%. If you change the brush on one of those layers, it is remembered next time
you come back to it. Other layers are never touched.

**Shade colours**: while the Shading layer is selected, Brush Studio shows a "Shade" row of six tinted shadow colours (lavender,
blue-grey, rose, tan, violet, slate). Tap one to make it the brush colour. Tinted shadows look better under Multiply than grey/black.
