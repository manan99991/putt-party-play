package com.handytools.app.tools

/** Why a sealed key couldn't be opened: for good (it was made on another phone, or is damaged), or only for now (the phone's key store is busy). */
object Keys {
    fun onlyForNow(e: Throwable): Boolean {
        val all = generateSequence(e) { it.cause }.take(8).toList()
        if (all.any { it is javax.crypto.BadPaddingException || it.message.orEmpty().contains("verif", ignoreCase = true) || it.javaClass.simpleName == "KeyPermanentlyInvalidatedException" }) return false
        return all.any { it is java.security.GeneralSecurityException || it is java.security.ProviderException || it is java.io.IOException }
    }
}
