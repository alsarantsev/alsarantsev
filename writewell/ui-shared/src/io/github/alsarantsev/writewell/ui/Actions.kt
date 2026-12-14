package io.github.alsarantsev.writewell.ui

import io.github.alsarantsev.writewell.core.CheckController

/** Wires the panel's buttons to a [CheckController]. */
fun CheckController.panelActions(): CheckActions = CheckActions(
    accept = { id, replacement -> accept(id, replacement) },
    dismiss = { id -> dismiss(id) },
    acceptAll = { acceptAll() },
    undo = { undo() },
    addToDictionary = { word -> addToDictionary(word) },
    rewrite = { style -> rewrite(style) },
    applyRewrite = { applyRewrite() },
    discardRewrite = { discardRewrite() },
)
