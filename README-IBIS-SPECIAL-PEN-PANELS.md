# Special Pen panels: ibis Paint X replica

Both Liquify panels were rebuilt to match two ibis Paint X screenshots (colours and sizes sampled from the
images; every size is stored as a 720 px-wide reference value and scaled to the real screen width).

- Compact panel (`showSpecialPenSettings`): translucent charcoal card (reads #7D7D7D on white paper), title +
  solid white gear, darker inset card, ONE white-outlined 5-cell strip (crescent / hourglass / four-lobe /
  scribble / eraser, selected cell filled white) with the round black "sliders" button outside it,
  `Thickness  100.0px` row, black (-)/(+) buttons and a thin blue/grey slider with a large white thumb.
- Detail panel (`showLiquifySettings`): back chevron + `Special Pen(11)`, pink woven preview card with a
  red grid that bends per Liquify type, Strength row, full-width black Reset pill, open translucent band
  (canvas shows through), `Liquify Type` strip, Thickness row. The chevron returns to the compact panel.
- New file: `IbisSpecialPenPanel.kt` (custom views + shared style constants).

Known gap: Ava has no Liquify "Eraser" engine mode, so the 5th cell is shown for layout fidelity and tapping it
shows a toast. Not compiled or run in the editing environment - verify with the GitHub Actions build.
