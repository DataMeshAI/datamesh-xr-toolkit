// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiKitSizes
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import com.datamesh.xr.toolkit.spec.XrUiVersion

/**
 * A kit for the extension point's tests: the pump fixtures' `industrial` nodes, drawn as a line of text. A field node
 * takes dictated speech, and while it holds an unconfirmed value its confirm word `Done` is a voice command that sets
 * the host's field. Small sizes, so the views fit the Aura's band.
 */
internal class FakeKit(
    override val version: XrUiVersion = XrUiVersion(1, 0),
    private val refuse: String? = null,
) : XrUiKitRenderer {
    override val name: String = "industrial"
    val bound = mutableListOf<FakeBinding>()

    override val sizes: XrUiKitSizes = XrUiKitSizes { n, _ ->
        when (n.type) {
            "industrial.cutaway" -> null
            else -> XrUiSizeDp(240.0, 56.0)
        }
    }

    override fun handles(type: String): Boolean = type in TYPES

    override fun inScene(node: XrUiKitNode): Boolean = node.type == "industrial.cutaway"

    override fun check(node: XrUiKitNode, path: String, doc: XrUiDoc, host: XrUiHost): List<XrUiIssue> =
        if (node.type == refuse) listOf(XrUiIssue(XrUiSeverity.ERROR, "fake.refused", path, "refused", 0, 0)) else emptyList()

    override fun bind(node: XrUiKitNode, doc: XrUiDoc, host: XrUiHost): XrUiKitBinding = FakeBinding(node, host).also { bound += it }

    class FakeBinding(override val node: XrUiKitNode, private val host: XrUiHost) : XrUiKitBinding {
        private val fieldName = node.properties["field"] as? String
        var heard: String? = null
        var capturing = false
        val speech = mutableListOf<String>()

        override val capturesSpeech: Boolean get() = capturing

        @Composable
        override fun Content(modifier: Modifier) {
            Text("kit ${node.type}", modifier.testTag("kit:${node.type}"))
        }

        override val voiceCommands: List<XrCommand>
            get() = if (fieldName != null && heard != null) {
                listOf(XrCommand("Done", null, CommandStyle.TONAL) { host.setField(fieldName, heard!!); heard = null })
            } else {
                emptyList()
            }

        override fun onSpeech(text: String): Boolean {
            if (fieldName == null) return false
            speech += text
            heard = text
            return true
        }
    }

    companion object {
        val TYPES = setOf("industrial.trend", "industrial.cutaway", "industrial.numberConfirm", "industrial.voiceField")
    }
}
