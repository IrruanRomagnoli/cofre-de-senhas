package com.example.cofresenhas

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.widget.RemoteViews

/**
 * Serviço de preenchimento automático do Android. Como o cofre está cifrado,
 * [onFillRequest] devolve uma resposta que exige autenticação: ao tocá-la, o
 * sistema abre a [AutofillAuthActivity], que decifra o cofre e preenche.
 */
class CofreAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        try {
            val structure = request.fillContexts.lastOrNull()?.structure
            if (structure == null) { callback.onSuccess(null); return }

            val parsed = AutofillParser.parse(structure)
            if (!parsed.hasFields) { callback.onSuccess(null); return }

            val autofillIds = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()

            val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                setTextViewText(android.R.id.text1, "🔒 Cofre de Senhas — desbloquear")
            }

            val authIntent = Intent(this, AutofillAuthActivity::class.java).apply {
                putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, parsed.usernameId)
                putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
                putExtra(AutofillAuthActivity.EXTRA_PACKAGE, parsed.packageName)
                putExtra(AutofillAuthActivity.EXTRA_DOMAIN, parsed.webDomain)
            }

            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
            else PendingIntent.FLAG_CANCEL_CURRENT

            val pending = PendingIntent.getActivity(this, REQUEST_CODE, authIntent, flags)

            val response = FillResponse.Builder()
                .setAuthentication(autofillIds, pending.intentSender, presentation)
                .build()

            callback.onSuccess(response)
        } catch (e: Exception) {
            // Em qualquer falha, não preenche (nunca derruba o app que pediu).
            callback.onSuccess(null)
        }
    }

    // Salvamento automático de novas senhas fica como trabalho futuro.
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    companion object {
        private const val REQUEST_CODE = 1001
    }
}
