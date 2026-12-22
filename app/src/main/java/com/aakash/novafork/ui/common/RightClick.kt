package com.aakash.novafork.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * A mouse's right button (DeX, a Chromebook, a mouse on a tablet) does what press and hold does:
 * opens the menu. Goes before the clickable it belongs to, so the press never counts as a tap
 * there. Null leaves the button alone.
 */
internal fun Modifier.rightClick(onRightClick: (() -> Unit)?): Modifier =
    if (onRightClick == null) this else this then RightClickElement(onRightClick)

private data class RightClickElement(val onRightClick: () -> Unit) : ModifierNodeElement<RightClickNode>() {
    override fun create() = RightClickNode(onRightClick)

    override fun update(node: RightClickNode) {
        node.onRightClick = onRightClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "rightClick"
    }
}

private class RightClickNode(var onRightClick: () -> Unit) : Modifier.Node(), PointerInputModifierNode {
    /** The right button went down here and is not up again yet. */
    private var held = false

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // Taken on the way down to the clickable, which then finds it used.
        if (pass != PointerEventPass.Initial) return
        if (!held) {
            val mouse = pointerEvent.changes.firstOrNull()?.type == PointerType.Mouse
            held = mouse && pointerEvent.type == PointerEventType.Press && pointerEvent.buttons.isSecondaryPressed
            if (!held) return
        }
        pointerEvent.changes.forEach { it.consume() }
        // Opens as the button comes up, so letting go can't dismiss the menu again.
        if (pointerEvent.changes.none { it.pressed }) {
            held = false
            onRightClick()
        }
    }

    override fun onCancelPointerInput() {
        held = false
    }
}
