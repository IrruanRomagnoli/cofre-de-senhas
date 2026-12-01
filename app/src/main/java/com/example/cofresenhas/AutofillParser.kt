package com.example.cofresenhas

import android.app.assist.AssistStructure
import android.app.assist.AssistStructure.ViewNode
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

/**
 * Localiza os campos de "usuário" e "senha" na tela do app/site, usando (nesta
 * ordem) os autofillHints, o inputType e, por fim, uma heurística por texto.
 */
object AutofillParser {

    data class ParsedFields(
        var usernameId: AutofillId? = null,
        var passwordId: AutofillId? = null,
        var packageName: String? = null,
        var webDomain: String? = null
    ) {
        val hasFields: Boolean get() = usernameId != null || passwordId != null
    }

    fun parse(structure: AssistStructure): ParsedFields {
        val result = ParsedFields(packageName = structure.activityComponent?.packageName)
        for (i in 0 until structure.windowNodeCount) {
            traverse(structure.getWindowNodeAt(i).rootViewNode, result)
        }
        return result
    }

    private fun traverse(node: ViewNode, result: ParsedFields) {
        val id = node.autofillId
        if (id != null) {
            when {
                isPasswordField(node) && result.passwordId == null -> result.passwordId = id
                isUsernameField(node) && result.usernameId == null -> result.usernameId = id
            }
        }
        node.webDomain?.let { if (result.webDomain.isNullOrEmpty() && it.isNotEmpty()) result.webDomain = it }
        for (i in 0 until node.childCount) traverse(node.getChildAt(i), result)
    }

    private fun isPasswordField(node: ViewNode): Boolean {
        node.autofillHints?.let { hints ->
            if (hints.any { it.equals(View.AUTOFILL_HINT_PASSWORD, true) }) return true
        }
        val type = node.inputType
        val cls = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        val textPwd = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        val numPwd = cls == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        return textPwd || numPwd
    }

    private fun isUsernameField(node: ViewNode): Boolean {
        node.autofillHints?.let { hints ->
            if (hints.any {
                    it.equals(View.AUTOFILL_HINT_USERNAME, true) ||
                    it.equals(View.AUTOFILL_HINT_EMAIL_ADDRESS, true)
                }) return true
        }
        val haystack = listOfNotNull(node.hint, node.idEntry).joinToString(" ").lowercase()
        return listOf("user", "usuario", "usuário", "email", "e-mail", "login", "mail")
            .any { haystack.contains(it) }
    }
}
