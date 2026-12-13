package com.memelab.editor

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.setContent

/** Owns the Compose editor root and the two Android Views embedded inside its workspace. */
internal object EditorComposeHost {
    fun create(
        activity: ComponentActivity,
        viewModel: EditorViewModel,
        callbacks: EditorShellCallbacks,
        transformDockFrame: View,
        canvasFrame: View
    ): ComposeView = ComposeView(activity).apply {
        setContent {
            AvaEditorShell(viewModel, callbacks, transformDock = {
                AndroidView(factory = {
                    (transformDockFrame.parent as? ViewGroup)?.removeView(transformDockFrame)
                    transformDockFrame.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    transformDockFrame
                }, modifier = Modifier.fillMaxSize())
            }) {
                AndroidView(factory = {
                    // The canvas was assembled by the existing native view builder. Reset its
                    // old weighted params when Compose takes ownership of the workspace slot.
                    canvasFrame.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    canvasFrame
                }, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
