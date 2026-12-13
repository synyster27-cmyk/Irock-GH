package com.memelab.editor

/** Selection composition modes shared by the canvas engine and editor controls. */
enum class SelectionMode { SET, ADD, SUBTRACT }

/** Active canvas interaction modes. Kept separate from the View implementation. */
enum class CanvasTool {
    BRUSH, SMUDGE, SOFTEN, FILL, SURROUNDING_FILL, SURROUNDING_ERASER,
    SELECTION_BRUSH, SELECTION_ERASER, MAGIC_WAND, LASSO, POLYGONAL_LASSO,
    MAGNETIC_LASSO, SELECT_BY_COLOR, EYEDROPPER, FRAME_DIVIDER, VECTOR_SHAPE,
    VECTOR_SELECT, VECTOR_PEN, SPECIAL_LASSO_FILL, SPECIAL_LASSO_ERASER,
    SPECIAL_LIQUIFY, SPECIAL_COPY, SPECIAL_GRADATION, VECTOR_ERASER, HEALING_CLONE
}
