package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface PassAnderRoute {
    @Serializable data object Welcome : PassAnderRoute
    @Serializable data object Register : PassAnderRoute
    @Serializable data class VerifyEmail(val email: String, val devCode: String? = null) : PassAnderRoute
    @Serializable data object Login : PassAnderRoute
    @Serializable data object MasterPasswordSetup : PassAnderRoute
    @Serializable data object VaultUnlock : PassAnderRoute
    @Serializable data object Dashboard : PassAnderRoute
    @Serializable data class EntryList(
        val filterType: String? = null,
        val folder: String? = null,
        val favoritesOnly: Boolean = false
    ) : PassAnderRoute
    @Serializable data class SearchResults(val initialQuery: String = "") : PassAnderRoute
    @Serializable data class EntryDetail(val entryId: String) : PassAnderRoute
    @Serializable data class EntryEditor(val entryId: String? = null) : PassAnderRoute
    @Serializable data object Categories : PassAnderRoute
    @Serializable data object Folders : PassAnderRoute
    @Serializable data object SecurityOverview : PassAnderRoute
    @Serializable data object Devices : PassAnderRoute
    @Serializable data object QrPairShow : PassAnderRoute
    @Serializable data object QrPairScan : PassAnderRoute
    @Serializable data object Settings : PassAnderRoute
    @Serializable data object AccountSettings : PassAnderRoute
    @Serializable data object TotpSettings : PassAnderRoute
    @Serializable data object LanguageSettings : PassAnderRoute
    @Serializable data object SupportTickets : PassAnderRoute
    @Serializable data object About : PassAnderRoute
}
