package dev.sovkey.app.ui

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class LanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String
)

@Immutable
private class JsonAppStrings(
    private val map: Map<String, String>,
    private val fallback: AppStrings
) : AppStrings {
    override val setupTitle: String get() = map["setupTitle"] ?: fallback.setupTitle
    override val setupSubtitle: String get() = map["setupSubtitle"] ?: fallback.setupSubtitle
    override val masterPassword: String get() = map["masterPassword"] ?: fallback.masterPassword
    override val confirmPassword: String get() = map["confirmPassword"] ?: fallback.confirmPassword
    override val createAndOpen: String get() = map["createAndOpen"] ?: fallback.createAndOpen
    override val restoreBackup: String get() = map["restoreBackup"] ?: fallback.restoreBackup
    override val unlockTitle: String get() = map["unlockTitle"] ?: fallback.unlockTitle
    override val unlockSubtitle: String get() = map["unlockSubtitle"] ?: fallback.unlockSubtitle
    override val unlockBtn: String get() = map["unlockBtn"] ?: fallback.unlockBtn
    override val unlockBioBtn: String get() = map["unlockBioBtn"] ?: fallback.unlockBioBtn
    override val wrongPassword: String get() = map["wrongPassword"] ?: fallback.wrongPassword
    override val min8Chars: String get() = map["min8Chars"] ?: fallback.min8Chars
    override val passMismatch: String get() = map["passMismatch"] ?: fallback.passMismatch
    override val cooldownWait: String get() = map["cooldownWait"] ?: fallback.cooldownWait
    override val searchHint: String get() = map["searchHint"] ?: fallback.searchHint
    override val tabAll: String get() = map["tabAll"] ?: fallback.tabAll
    override val tabTotp: String get() = map["tabTotp"] ?: fallback.tabTotp
    override val tabNotes: String get() = map["tabNotes"] ?: fallback.tabNotes
    override val emptyVault: String get() = map["emptyVault"] ?: fallback.emptyVault
    override val emptySearch: String get() = map["emptySearch"] ?: fallback.emptySearch
    override val untitled: String get() = map["untitled"] ?: fallback.untitled
    override val noLogin: String get() = map["noLogin"] ?: fallback.noLogin
    override val newEntry: String get() = map["newEntry"] ?: fallback.newEntry
    override val editEntry: String get() = map["editEntry"] ?: fallback.editEntry
    override val typeLogin: String get() = map["typeLogin"] ?: fallback.typeLogin
    override val typeNote: String get() = map["typeNote"] ?: fallback.typeNote
    override val fieldName: String get() = map["fieldName"] ?: fallback.fieldName
    override val fieldUrl: String get() = map["fieldUrl"] ?: fallback.fieldUrl
    override val fieldSso: String get() = map["fieldSso"] ?: fallback.fieldSso
    override val ssoStandard: String get() = map["ssoStandard"] ?: fallback.ssoStandard
    override val fieldLogin: String get() = map["fieldLogin"] ?: fallback.fieldLogin
    override val fieldPassword: String get() = map["fieldPassword"] ?: fallback.fieldPassword
    override val fieldTotp: String get() = map["fieldTotp"] ?: fallback.fieldTotp
    override val fieldNotes: String get() = map["fieldNotes"] ?: fallback.fieldNotes
    override val generateBtn: String get() = map["generateBtn"] ?: fallback.generateBtn
    override val passphraseBtn: String get() = map["passphraseBtn"] ?: fallback.passphraseBtn
    override val scanQrBtn: String get() = map["scanQrBtn"] ?: fallback.scanQrBtn
    override val saveBtn: String get() = map["saveBtn"] ?: fallback.saveBtn
    override val deleteBtn: String get() = map["deleteBtn"] ?: fallback.deleteBtn
    override val cancel: String get() = map["cancel"] ?: fallback.cancel
    override val close: String get() = map["close"] ?: fallback.close
    override val copied: String get() = map["copied"] ?: fallback.copied
    override val saved: String get() = map["saved"] ?: fallback.saved
    override val movedToTrash: String get() = map["movedToTrash"] ?: fallback.movedToTrash
    override val restored: String get() = map["restored"] ?: fallback.restored
    override val strengthWeak: String get() = map["strengthWeak"] ?: fallback.strengthWeak
    override val strengthFair: String get() = map["strengthFair"] ?: fallback.strengthFair
    override val strengthGood: String get() = map["strengthGood"] ?: fallback.strengthGood
    override val strengthStrong: String get() = map["strengthStrong"] ?: fallback.strengthStrong
    override val reusedTag: String get() = map["reusedTag"] ?: fallback.reusedTag
    override val breachedTag: String get() = map["breachedTag"] ?: fallback.breachedTag
    override val sharedWith: String get() = map["sharedWith"] ?: fallback.sharedWith
    override val signInWith: String get() = map["signInWith"] ?: fallback.signInWith
    override val settingsTitle: String get() = map["settingsTitle"] ?: fallback.settingsTitle
    override val appearanceSection: String get() = map["appearanceSection"] ?: fallback.appearanceSection
    override val themeLabel: String get() = map["themeLabel"] ?: fallback.themeLabel
    override val themeAuto: String get() = map["themeAuto"] ?: fallback.themeAuto
    override val themeDark: String get() = map["themeDark"] ?: fallback.themeDark
    override val themeLight: String get() = map["themeLight"] ?: fallback.themeLight
    override val languageLabel: String get() = map["languageLabel"] ?: fallback.languageLabel
    override val langAuto: String get() = map["langAuto"] ?: fallback.langAuto
    override val securitySection: String get() = map["securitySection"] ?: fallback.securitySection
    override val bioTitle: String get() = map["bioTitle"] ?: fallback.bioTitle
    override val bioEnable: String get() = map["bioEnable"] ?: fallback.bioEnable
    override val bioDisable: String get() = map["bioDisable"] ?: fallback.bioDisable
    override val bioEnabledMsg: String get() = map["bioEnabledMsg"] ?: fallback.bioEnabledMsg
    override val autofillSection: String get() = map["autofillSection"] ?: fallback.autofillSection
    override val autofillDesc: String get() = map["autofillDesc"] ?: fallback.autofillDesc
    override val openAutofillSettings: String get() = map["openAutofillSettings"] ?: fallback.openAutofillSettings
    override val autoCopyTotpLabel: String get() = map["autoCopyTotpLabel"] ?: fallback.autoCopyTotpLabel
    override val browserAutofillHint: String get() = map["browserAutofillHint"] ?: fallback.browserAutofillHint
    override val totpCopiedToast: String get() = map["totpCopiedToast"] ?: fallback.totpCopiedToast
    override val autofillPickTotpHint: String get() = map["autofillPickTotpHint"] ?: fallback.autofillPickTotpHint
    override val passkeySaveTitle: String get() = map["passkeySaveTitle"] ?: fallback.passkeySaveTitle
    override val openPasskeySettingsBtn: String get() = map["openPasskeySettingsBtn"] ?: fallback.openPasskeySettingsBtn
    override val addQuickTileBtn: String get() = map["addQuickTileBtn"] ?: fallback.addQuickTileBtn
    override val quickTileAddedMsg: String get() = map["quickTileAddedMsg"] ?: fallback.quickTileAddedMsg
    override val quickTileHint: String get() = map["quickTileHint"] ?: fallback.quickTileHint
    override val tabPasskeys: String get() = map["tabPasskeys"] ?: fallback.tabPasskeys
    override val showFaviconsLabel: String get() = map["showFaviconsLabel"] ?: fallback.showFaviconsLabel
    override val autoLockLabel: String get() = map["autoLockLabel"] ?: fallback.autoLockLabel
    override val autoLockNever: String get() = map["autoLockNever"] ?: fallback.autoLockNever
    override val settingsTabGeneral: String get() = map["settingsTabGeneral"] ?: fallback.settingsTabGeneral
    override val settingsTabSecurity: String get() = map["settingsTabSecurity"] ?: fallback.settingsTabSecurity
    override val settingsTabSync: String get() = map["settingsTabSync"] ?: fallback.settingsTabSync
    override val passkeyAttachLabel: String get() = map["passkeyAttachLabel"] ?: fallback.passkeyAttachLabel
    override val passkeyCreateNewOption: String get() = map["passkeyCreateNewOption"] ?: fallback.passkeyCreateNewOption
    override val passkeysSectionTitle: String get() = map["passkeysSectionTitle"] ?: fallback.passkeysSectionTitle
    override val mergeDuplicateBtn: String get() = map["mergeDuplicateBtn"] ?: fallback.mergeDuplicateBtn
    override val mergeDialogTitle: String get() = map["mergeDialogTitle"] ?: fallback.mergeDialogTitle
    override val mergeDialogHint: String get() = map["mergeDialogHint"] ?: fallback.mergeDialogHint
    override val mergedToast: String get() = map["mergedToast"] ?: fallback.mergedToast
    override val copyPasswordBtn: String get() = map["copyPasswordBtn"] ?: fallback.copyPasswordBtn
    override val liveTotpChipSub: String get() = map["liveTotpChipSub"] ?: fallback.liveTotpChipSub
    override val healthTitle: String get() = map["healthTitle"] ?: fallback.healthTitle
    override val healthCardTitle: String get() = map["healthCardTitle"] ?: fallback.healthCardTitle
    override val healthCardDesc: String get() = map["healthCardDesc"] ?: fallback.healthCardDesc
    override val healthOpenBtn: String get() = map["healthOpenBtn"] ?: fallback.healthOpenBtn
    override val healthStatWeak: String get() = map["healthStatWeak"] ?: fallback.healthStatWeak
    override val healthStatReused: String get() = map["healthStatReused"] ?: fallback.healthStatReused
    override val healthStatBreached: String get() = map["healthStatBreached"] ?: fallback.healthStatBreached
    override val healthAllGood: String get() = map["healthAllGood"] ?: fallback.healthAllGood
    override val healthNoPasswords: String get() = map["healthNoPasswords"] ?: fallback.healthNoPasswords
    override val healthIssuesSummary: String get() = map["healthIssuesSummary"] ?: fallback.healthIssuesSummary
    override val hibpCheckBtn: String get() = map["hibpCheckBtn"] ?: fallback.hibpCheckBtn
    override val hibpChecking: String get() = map["hibpChecking"] ?: fallback.hibpChecking
    override val hibpPrivacyNote: String get() = map["hibpPrivacyNote"] ?: fallback.hibpPrivacyNote
    override val hibpCleanMsg: String get() = map["hibpCleanMsg"] ?: fallback.hibpCleanMsg
    override val hibpFoundPrefix: String get() = map["hibpFoundPrefix"] ?: fallback.hibpFoundPrefix
    override val passHistoryTitle: String get() = map["passHistoryTitle"] ?: fallback.passHistoryTitle
    override val passHistoryRestore: String get() = map["passHistoryRestore"] ?: fallback.passHistoryRestore
    override val passHistoryRestored: String get() = map["passHistoryRestored"] ?: fallback.passHistoryRestored
    override val genTitle: String get() = map["genTitle"] ?: fallback.genTitle
    override val genModePassword: String get() = map["genModePassword"] ?: fallback.genModePassword
    override val genModePassphrase: String get() = map["genModePassphrase"] ?: fallback.genModePassphrase
    override val genLengthLabel: String get() = map["genLengthLabel"] ?: fallback.genLengthLabel
    override val genWordsLabel: String get() = map["genWordsLabel"] ?: fallback.genWordsLabel
    override val genUpper: String get() = map["genUpper"] ?: fallback.genUpper
    override val genLower: String get() = map["genLower"] ?: fallback.genLower
    override val genDigits: String get() = map["genDigits"] ?: fallback.genDigits
    override val genSymbols: String get() = map["genSymbols"] ?: fallback.genSymbols
    override val genNoAmbiguous: String get() = map["genNoAmbiguous"] ?: fallback.genNoAmbiguous
    override val genSeparatorLabel: String get() = map["genSeparatorLabel"] ?: fallback.genSeparatorLabel
    override val genSpaceSep: String get() = map["genSpaceSep"] ?: fallback.genSpaceSep
    override val genCapitalize: String get() = map["genCapitalize"] ?: fallback.genCapitalize
    override val genIncludeNumber: String get() = map["genIncludeNumber"] ?: fallback.genIncludeNumber
    override val genCopyBtn: String get() = map["genCopyBtn"] ?: fallback.genCopyBtn
    override val genCreateEntryBtn: String get() = map["genCreateEntryBtn"] ?: fallback.genCreateEntryBtn
    override val genSessionHistoryTitle: String get() = map["genSessionHistoryTitle"] ?: fallback.genSessionHistoryTitle
    override val genSessionHistoryHint: String get() = map["genSessionHistoryHint"] ?: fallback.genSessionHistoryHint
    override val genClearHistoryBtn: String get() = map["genClearHistoryBtn"] ?: fallback.genClearHistoryBtn
    override val genQuickToast: String get() = map["genQuickToast"] ?: fallback.genQuickToast
    override val autofillSaveTitle: String get() = map["autofillSaveTitle"] ?: fallback.autofillSaveTitle
    override val autofillUpdateTitle: String get() = map["autofillUpdateTitle"] ?: fallback.autofillUpdateTitle
    override val autofillUpdatePrefix: String get() = map["autofillUpdatePrefix"] ?: fallback.autofillUpdatePrefix
    override val autofillSaveTargetLabel: String get() = map["autofillSaveTargetLabel"] ?: fallback.autofillSaveTargetLabel
    override val autofillSavedToast: String get() = map["autofillSavedToast"] ?: fallback.autofillSavedToast
    override val autofillBindAppLabel: String get() = map["autofillBindAppLabel"] ?: fallback.autofillBindAppLabel
    override val lockScreenOffLabel: String get() = map["lockScreenOffLabel"] ?: fallback.lockScreenOffLabel
    override val lockScreenOffDesc: String get() = map["lockScreenOffDesc"] ?: fallback.lockScreenOffDesc
    override val requireBioPasskeyLabel: String get() = map["requireBioPasskeyLabel"] ?: fallback.requireBioPasskeyLabel
    override val requireBioPasskeyDesc: String get() = map["requireBioPasskeyDesc"] ?: fallback.requireBioPasskeyDesc
    override val hideTotpLabel: String get() = map["hideTotpLabel"] ?: fallback.hideTotpLabel
    override val hideTotpTapHint: String get() = map["hideTotpTapHint"] ?: fallback.hideTotpTapHint
    override val changeMasterBtn: String get() = map["changeMasterBtn"] ?: fallback.changeMasterBtn
    override val changeMasterTitle: String get() = map["changeMasterTitle"] ?: fallback.changeMasterTitle
    override val currentMasterLabel: String get() = map["currentMasterLabel"] ?: fallback.currentMasterLabel
    override val newMasterLabel: String get() = map["newMasterLabel"] ?: fallback.newMasterLabel
    override val masterChangedToast: String get() = map["masterChangedToast"] ?: fallback.masterChangedToast
    override val aliasSectionTitle: String get() = map["aliasSectionTitle"] ?: fallback.aliasSectionTitle
    override val aliasProviderLabel: String get() = map["aliasProviderLabel"] ?: fallback.aliasProviderLabel
    override val aliasKeyLabel: String get() = map["aliasKeyLabel"] ?: fallback.aliasKeyLabel
    override val aliasGenBtn: String get() = map["aliasGenBtn"] ?: fallback.aliasGenBtn
    override val aliasCreatedToast: String get() = map["aliasCreatedToast"] ?: fallback.aliasCreatedToast
    override val customFieldsTitle: String get() = map["customFieldsTitle"] ?: fallback.customFieldsTitle
    override val addCustomFieldBtn: String get() = map["addCustomFieldBtn"] ?: fallback.addCustomFieldBtn
    override val customFieldNameHint: String get() = map["customFieldNameHint"] ?: fallback.customFieldNameHint
    override val customFieldValueHint: String get() = map["customFieldValueHint"] ?: fallback.customFieldValueHint
    override val tagsFieldLabel: String get() = map["tagsFieldLabel"] ?: fallback.tagsFieldLabel
    override val autoBackupTitle: String get() = map["autoBackupTitle"] ?: fallback.autoBackupTitle
    override val autoBackupDesc: String get() = map["autoBackupDesc"] ?: fallback.autoBackupDesc
    override val autoBackupPickBtn: String get() = map["autoBackupPickBtn"] ?: fallback.autoBackupPickBtn
    override val autoBackupNowBtn: String get() = map["autoBackupNowBtn"] ?: fallback.autoBackupNowBtn
    override val autoBackupDisableBtn: String get() = map["autoBackupDisableBtn"] ?: fallback.autoBackupDisableBtn
    override val autoBackupSavedToast: String get() = map["autoBackupSavedToast"] ?: fallback.autoBackupSavedToast
    override val autoBackupOffStatus: String get() = map["autoBackupOffStatus"] ?: fallback.autoBackupOffStatus
    override val importBtn: String get() = map["importBtn"] ?: fallback.importBtn
    override val importTitle: String get() = map["importTitle"] ?: fallback.importTitle
    override val importDesc: String get() = map["importDesc"] ?: fallback.importDesc
    override val importScanGauthBtn: String get() = map["importScanGauthBtn"] ?: fallback.importScanGauthBtn
    override val importFileBtn: String get() = map["importFileBtn"] ?: fallback.importFileBtn
    override val importPasteHint: String get() = map["importPasteHint"] ?: fallback.importPasteHint
    override val importRunBtn: String get() = map["importRunBtn"] ?: fallback.importRunBtn
    override val swipeFavAdded: String get() = map["swipeFavAdded"] ?: fallback.swipeFavAdded
    override val swipeFavRemoved: String get() = map["swipeFavRemoved"] ?: fallback.swipeFavRemoved
    override val allowScreenshotsLabel: String get() = map["allowScreenshotsLabel"] ?: fallback.allowScreenshotsLabel
    override val allowScreenshotsDesc: String get() = map["allowScreenshotsDesc"] ?: fallback.allowScreenshotsDesc
    override val smartQrTitle: String get() = map["smartQrTitle"] ?: fallback.smartQrTitle
    override val smartQrHint: String get() = map["smartQrHint"] ?: fallback.smartQrHint
    override val smartQrFound2fa: String get() = map["smartQrFound2fa"] ?: fallback.smartQrFound2fa
    override val smartQrUnrecognized: String get() = map["smartQrUnrecognized"] ?: fallback.smartQrUnrecognized
    override val smartQrRescan: String get() = map["smartQrRescan"] ?: fallback.smartQrRescan
    override val smartQrAttachedToast: String get() = map["smartQrAttachedToast"] ?: fallback.smartQrAttachedToast
    override val duplicateBtn: String get() = map["duplicateBtn"] ?: fallback.duplicateBtn
    override val copySuffix: String get() = map["copySuffix"] ?: fallback.copySuffix
    override val duplicatedToast: String get() = map["duplicatedToast"] ?: fallback.duplicatedToast
    override val clipboardClearLabel: String get() = map["clipboardClearLabel"] ?: fallback.clipboardClearLabel
    override val urlMatchModeLabel: String get() = map["urlMatchModeLabel"] ?: fallback.urlMatchModeLabel
    override val urlMatchBase: String get() = map["urlMatchBase"] ?: fallback.urlMatchBase
    override val urlMatchHost: String get() = map["urlMatchHost"] ?: fallback.urlMatchHost
    override val urlMatchExact: String get() = map["urlMatchExact"] ?: fallback.urlMatchExact
    override val urlMatchNever: String get() = map["urlMatchNever"] ?: fallback.urlMatchNever
    override val emptyTrashBtn: String get() = map["emptyTrashBtn"] ?: fallback.emptyTrashBtn
    override val emptyTrashConfirm: String get() = map["emptyTrashConfirm"] ?: fallback.emptyTrashConfirm
    override val trashEmptiedToast: String get() = map["trashEmptiedToast"] ?: fallback.trashEmptiedToast
    override val backupReminderTitle: String get() = map["backupReminderTitle"] ?: fallback.backupReminderTitle
    override val backupReminderDesc: String get() = map["backupReminderDesc"] ?: fallback.backupReminderDesc
    override val backupReminderAction: String get() = map["backupReminderAction"] ?: fallback.backupReminderAction
    override val plainExportBtn: String get() = map["plainExportBtn"] ?: fallback.plainExportBtn
    override val plainExportTitle: String get() = map["plainExportTitle"] ?: fallback.plainExportTitle
    override val plainExportWarn: String get() = map["plainExportWarn"] ?: fallback.plainExportWarn
    override val exportCsvBtn: String get() = map["exportCsvBtn"] ?: fallback.exportCsvBtn
    override val exportJsonBtn: String get() = map["exportJsonBtn"] ?: fallback.exportJsonBtn
    override val exportedToast: String get() = map["exportedToast"] ?: fallback.exportedToast
    override val emergencySheetBtn: String get() = map["emergencySheetBtn"] ?: fallback.emergencySheetBtn
    override val emergencySheetDesc: String get() = map["emergencySheetDesc"] ?: fallback.emergencySheetDesc
    override val sortRecent: String get() = map["sortRecent"] ?: fallback.sortRecent
    override val sortName: String get() = map["sortName"] ?: fallback.sortName
    override val sortUpdated: String get() = map["sortUpdated"] ?: fallback.sortUpdated
    override val compactCardsLabel: String get() = map["compactCardsLabel"] ?: fallback.compactCardsLabel
    override val favoritesStripLabel: String get() = map["favoritesStripLabel"] ?: fallback.favoritesStripLabel
    override val ctxCopyLogin: String get() = map["ctxCopyLogin"] ?: fallback.ctxCopyLogin
    override val ctxCopyPass: String get() = map["ctxCopyPass"] ?: fallback.ctxCopyPass
    override val ctxCopy2fa: String get() = map["ctxCopy2fa"] ?: fallback.ctxCopy2fa
    override val ctxMoveTrash: String get() = map["ctxMoveTrash"] ?: fallback.ctxMoveTrash
    override val show2faQrBtn: String get() = map["show2faQrBtn"] ?: fallback.show2faQrBtn
    override val show2faQrTitle: String get() = map["show2faQrTitle"] ?: fallback.show2faQrTitle
    override val show2faQrWarn: String get() = map["show2faQrWarn"] ?: fallback.show2faQrWarn
    override val confirmIdentityTitle: String get() = map["confirmIdentityTitle"] ?: fallback.confirmIdentityTitle
    override val syncPresetGithub: String get() = map["syncPresetGithub"] ?: fallback.syncPresetGithub
    override val syncPresetCustom: String get() = map["syncPresetCustom"] ?: fallback.syncPresetCustom
    override val syncGistIdLabel: String get() = map["syncGistIdLabel"] ?: fallback.syncGistIdLabel
    override val syncGistTokenLabel: String get() = map["syncGistTokenLabel"] ?: fallback.syncGistTokenLabel
    override val syncGistCreateTokenBtn: String get() = map["syncGistCreateTokenBtn"] ?: fallback.syncGistCreateTokenBtn
    override val syncGistHint: String get() = map["syncGistHint"] ?: fallback.syncGistHint
    override val quickQrLabel: String get() = map["quickQrLabel"] ?: fallback.quickQrLabel
    override val quickGenLabel: String get() = map["quickGenLabel"] ?: fallback.quickGenLabel
    override val quickHealthLabel: String get() = map["quickHealthLabel"] ?: fallback.quickHealthLabel
    override val quickSyncLabel: String get() = map["quickSyncLabel"] ?: fallback.quickSyncLabel
    override val syncSection: String get() = map["syncSection"] ?: fallback.syncSection
    override val syncPresetLabel: String get() = map["syncPresetLabel"] ?: fallback.syncPresetLabel
    override val syncOff: String get() = map["syncOff"] ?: fallback.syncOff
    override val syncUrlLabel: String get() = map["syncUrlLabel"] ?: fallback.syncUrlLabel
    override val syncUserLabel: String get() = map["syncUserLabel"] ?: fallback.syncUserLabel
    override val syncPassLabel: String get() = map["syncPassLabel"] ?: fallback.syncPassLabel
    override val syncAutoLabel: String get() = map["syncAutoLabel"] ?: fallback.syncAutoLabel
    override val syncSaveBtn: String get() = map["syncSaveBtn"] ?: fallback.syncSaveBtn
    override val syncNowBtn: String get() = map["syncNowBtn"] ?: fallback.syncNowBtn
    override val syncNever: String get() = map["syncNever"] ?: fallback.syncNever
    override val syncRunning: String get() = map["syncRunning"] ?: fallback.syncRunning
    override val syncNeedPass: String get() = map["syncNeedPass"] ?: fallback.syncNeedPass
    override val syncDone: String get() = map["syncDone"] ?: fallback.syncDone
    override val p2pSection: String get() = map["p2pSection"] ?: fallback.p2pSection
    override val p2pDesc: String get() = map["p2pDesc"] ?: fallback.p2pDesc
    override val p2pSendBtn: String get() = map["p2pSendBtn"] ?: fallback.p2pSendBtn
    override val p2pRecvBtn: String get() = map["p2pRecvBtn"] ?: fallback.p2pRecvBtn
    override val p2pSendTitle: String get() = map["p2pSendTitle"] ?: fallback.p2pSendTitle
    override val p2pRecvTitle: String get() = map["p2pRecvTitle"] ?: fallback.p2pRecvTitle
    override val p2pCopyCode: String get() = map["p2pCopyCode"] ?: fallback.p2pCopyCode
    override val p2pScanCamera: String get() = map["p2pScanCamera"] ?: fallback.p2pScanCamera
    override val p2pPasteHint: String get() = map["p2pPasteHint"] ?: fallback.p2pPasteHint
    override val p2pRemotePassHint: String get() = map["p2pRemotePassHint"] ?: fallback.p2pRemotePassHint
    override val p2pMergeBtn: String get() = map["p2pMergeBtn"] ?: fallback.p2pMergeBtn
    override val p2pPasteClipboardBtn: String get() = map["p2pPasteClipboardBtn"] ?: fallback.p2pPasteClipboardBtn
    override val p2pMissingPrefix: String get() = map["p2pMissingPrefix"] ?: fallback.p2pMissingPrefix
    override val p2pReadyToMerge: String get() = map["p2pReadyToMerge"] ?: fallback.p2pReadyToMerge
    override val dataSection: String get() = map["dataSection"] ?: fallback.dataSection
    override val exportBackupBtn: String get() = map["exportBackupBtn"] ?: fallback.exportBackupBtn
    override val smartMergeFileBtn: String get() = map["smartMergeFileBtn"] ?: fallback.smartMergeFileBtn
    override val trashBtn: String get() = map["trashBtn"] ?: fallback.trashBtn
    override val trashEmpty: String get() = map["trashEmpty"] ?: fallback.trashEmpty
    override val restoreBtn: String get() = map["restoreBtn"] ?: fallback.restoreBtn
    override val deleteForeverBtn: String get() = map["deleteForeverBtn"] ?: fallback.deleteForeverBtn
    override val wipeVaultBtn: String get() = map["wipeVaultBtn"] ?: fallback.wipeVaultBtn
    override val wipeConfirm: String get() = map["wipeConfirm"] ?: fallback.wipeConfirm
    override val secSuffix: String get() = map["secSuffix"] ?: fallback.secSuffix
    override val langPickerTitle: String get() = map["langPickerTitle"] ?: fallback.langPickerTitle
    override val langSearchHint: String get() = map["langSearchHint"] ?: fallback.langSearchHint
    override val setupGistBtn: String get() = map["setupGistBtn"] ?: fallback.setupGistBtn
    override val setupGistTitle: String get() = map["setupGistTitle"] ?: fallback.setupGistTitle
    override val setupGistScanBtn: String get() = map["setupGistScanBtn"] ?: fallback.setupGistScanBtn
    override val setupGistTokenHint: String get() = map["setupGistTokenHint"] ?: fallback.setupGistTokenHint
    override val setupGistConnectBtn: String get() = map["setupGistConnectBtn"] ?: fallback.setupGistConnectBtn
    override val pairDeviceBtn: String get() = map["pairDeviceBtn"] ?: fallback.pairDeviceBtn
    override val pairDeviceTitle: String get() = map["pairDeviceTitle"] ?: fallback.pairDeviceTitle
    override val pairDeviceHint: String get() = map["pairDeviceHint"] ?: fallback.pairDeviceHint
    override val pairCopyCodeBtn: String get() = map["pairCopyCodeBtn"] ?: fallback.pairCopyCodeBtn
    override val pairCodeCopiedToast: String get() = map["pairCodeCopiedToast"] ?: fallback.pairCodeCopiedToast
    override val pairCodeAppliedToast: String get() = map["pairCodeAppliedToast"] ?: fallback.pairCodeAppliedToast
    override val saltAlignedToast: String get() = map["saltAlignedToast"] ?: fallback.saltAlignedToast
    override val saltAlignedBioToast: String get() = map["saltAlignedBioToast"] ?: fallback.saltAlignedBioToast
    override val kdfLabel: String get() = map["kdfLabel"] ?: fallback.kdfLabel
    override val kdfUpgradeBtn: String get() = map["kdfUpgradeBtn"] ?: fallback.kdfUpgradeBtn
    override val kdfUpgradeTitle: String get() = map["kdfUpgradeTitle"] ?: fallback.kdfUpgradeTitle
    override val kdfUpgradeDesc: String get() = map["kdfUpgradeDesc"] ?: fallback.kdfUpgradeDesc
    override val kdfUpgradedToast: String get() = map["kdfUpgradedToast"] ?: fallback.kdfUpgradedToast
    override val kdfUpgradedBioToast: String get() = map["kdfUpgradedBioToast"] ?: fallback.kdfUpgradedBioToast
    override val tabCards: String get() = map["tabCards"] ?: fallback.tabCards
    override val typeCard: String get() = map["typeCard"] ?: fallback.typeCard
    override val otpTypeLabel: String get() = map["otpTypeLabel"] ?: fallback.otpTypeLabel
    override val hotpCounterLabel: String get() = map["hotpCounterLabel"] ?: fallback.hotpCounterLabel
    override val hotpNextBtn: String get() = map["hotpNextBtn"] ?: fallback.hotpNextBtn
    override val hotpAdvancedToast: String get() = map["hotpAdvancedToast"] ?: fallback.hotpAdvancedToast
    override val cardHolderLabel: String get() = map["cardHolderLabel"] ?: fallback.cardHolderLabel
    override val cardNumberLabel: String get() = map["cardNumberLabel"] ?: fallback.cardNumberLabel
    override val cardExpiryLabel: String get() = map["cardExpiryLabel"] ?: fallback.cardExpiryLabel
    override val cardExpMonthLabel: String get() = map["cardExpMonthLabel"] ?: fallback.cardExpMonthLabel
    override val cardExpYearLabel: String get() = map["cardExpYearLabel"] ?: fallback.cardExpYearLabel
    override val cardCvvLabel: String get() = map["cardCvvLabel"] ?: fallback.cardCvvLabel
    override val cardPinLabel: String get() = map["cardPinLabel"] ?: fallback.cardPinLabel
    override val cardValidLuhn: String get() = map["cardValidLuhn"] ?: fallback.cardValidLuhn
    override val cardInvalidLuhn: String get() = map["cardInvalidLuhn"] ?: fallback.cardInvalidLuhn
    override val attachmentsTitle: String get() = map["attachmentsTitle"] ?: fallback.attachmentsTitle
    override val attachFileBtn: String get() = map["attachFileBtn"] ?: fallback.attachFileBtn
    override val attachmentSingleLabel: String get() = map["attachmentSingleLabel"] ?: fallback.attachmentSingleLabel
    override val downloadAttachmentBtn: String get() = map["downloadAttachmentBtn"] ?: fallback.downloadAttachmentBtn
    override val storageCardTitle: String get() = map["storageCardTitle"] ?: fallback.storageCardTitle
    override val attachmentAddedToast: String get() = map["attachmentAddedToast"] ?: fallback.attachmentAddedToast
    override val attachmentSavedToast: String get() = map["attachmentSavedToast"] ?: fallback.attachmentSavedToast
    override val attachmentTooLargeToast: String get() = map["attachmentTooLargeToast"] ?: fallback.attachmentTooLargeToast
    override val attachmentQuotaExceededToast: String get() = map["attachmentQuotaExceededToast"] ?: fallback.attachmentQuotaExceededToast
    override val tabIdentity: String get() = map["tabIdentity"] ?: fallback.tabIdentity
    override val typeIdentity: String get() = map["typeIdentity"] ?: fallback.typeIdentity
    override val idFullNameLabel: String get() = map["idFullNameLabel"] ?: fallback.idFullNameLabel
    override val idEmailLabel: String get() = map["idEmailLabel"] ?: fallback.idEmailLabel
    override val idPhoneLabel: String get() = map["idPhoneLabel"] ?: fallback.idPhoneLabel
    override val idCompanyLabel: String get() = map["idCompanyLabel"] ?: fallback.idCompanyLabel
    override val idAddressLabel: String get() = map["idAddressLabel"] ?: fallback.idAddressLabel
    override val idCityLabel: String get() = map["idCityLabel"] ?: fallback.idCityLabel
    override val idPostalLabel: String get() = map["idPostalLabel"] ?: fallback.idPostalLabel
    override val idCountryLabel: String get() = map["idCountryLabel"] ?: fallback.idCountryLabel
    override val idNumberLabel: String get() = map["idNumberLabel"] ?: fallback.idNumberLabel
    override val verifyBackupBtn: String get() = map["verifyBackupBtn"] ?: fallback.verifyBackupBtn
    override val verifyBackupTitle: String get() = map["verifyBackupTitle"] ?: fallback.verifyBackupTitle
    override val verifyBackupDesc: String get() = map["verifyBackupDesc"] ?: fallback.verifyBackupDesc
    override val verifyBackupRunBtn: String get() = map["verifyBackupRunBtn"] ?: fallback.verifyBackupRunBtn
    override val verifyBackupValid: String get() = map["verifyBackupValid"] ?: fallback.verifyBackupValid
    override val verifyBackupBadPass: String get() = map["verifyBackupBadPass"] ?: fallback.verifyBackupBadPass
    override val verifyBackupInvalidFile: String get() = map["verifyBackupInvalidFile"] ?: fallback.verifyBackupInvalidFile
    override val quickCopyTitle: String get() = map["quickCopyTitle"] ?: fallback.quickCopyTitle
    override val tileSubUnlocked: String get() = map["tileSubUnlocked"] ?: fallback.tileSubUnlocked
    override val tileSubLocked: String get() = map["tileSubLocked"] ?: fallback.tileSubLocked
    override val afChooseEntry: String get() = map["afChooseEntry"] ?: fallback.afChooseEntry
    override val afOtherEntries: String get() = map["afOtherEntries"] ?: fallback.afOtherEntries
    override val pkSaveDesc: String get() = map["pkSaveDesc"] ?: fallback.pkSaveDesc
    override val smartQrGithubConfirmTitle: String get() = map["smartQrGithubConfirmTitle"] ?: fallback.smartQrGithubConfirmTitle
    override val smartQrGithubConfirmWarn: String get() = map["smartQrGithubConfirmWarn"] ?: fallback.smartQrGithubConfirmWarn
    override val smartQrGithubNewGist: String get() = map["smartQrGithubNewGist"] ?: fallback.smartQrGithubNewGist
    override val smartQrGithubConfirmBtn: String get() = map["smartQrGithubConfirmBtn"] ?: fallback.smartQrGithubConfirmBtn
}

@Immutable
interface AppStrings {
    val setupTitle: String
    val setupSubtitle: String
    val masterPassword: String
    val confirmPassword: String
    val createAndOpen: String
    val restoreBackup: String
    val unlockTitle: String
    val unlockSubtitle: String
    val unlockBtn: String
    val unlockBioBtn: String
    val wrongPassword: String
    val min8Chars: String
    val passMismatch: String
    val cooldownWait: String
    val searchHint: String
    val tabAll: String
    val tabTotp: String
    val tabNotes: String
    val emptyVault: String
    val emptySearch: String
    val untitled: String
    val noLogin: String
    val newEntry: String
    val editEntry: String
    val typeLogin: String
    val typeNote: String
    val fieldName: String
    val fieldUrl: String
    val fieldSso: String
    val ssoStandard: String
    val fieldLogin: String
    val fieldPassword: String
    val fieldTotp: String
    val fieldNotes: String
    val generateBtn: String
    val passphraseBtn: String
    val scanQrBtn: String
    val saveBtn: String
    val deleteBtn: String
    val cancel: String
    val close: String
    val copied: String
    val saved: String
    val movedToTrash: String
    val restored: String
    val strengthWeak: String
    val strengthFair: String
    val strengthGood: String
    val strengthStrong: String
    val reusedTag: String
    val breachedTag: String
    val sharedWith: String
    val signInWith: String
    val settingsTitle: String
    val appearanceSection: String
    val themeLabel: String
    val themeAuto: String
    val themeDark: String
    val themeLight: String
    val languageLabel: String
    val langAuto: String
    val securitySection: String
    val bioTitle: String
    val bioEnable: String
    val bioDisable: String
    val bioEnabledMsg: String
    val autofillSection: String
    val autofillDesc: String
    val openAutofillSettings: String
    val autoCopyTotpLabel: String
    val browserAutofillHint: String
    val totpCopiedToast: String
    val autofillPickTotpHint: String
    val passkeySaveTitle: String
    val openPasskeySettingsBtn: String
    val addQuickTileBtn: String
    val quickTileAddedMsg: String
    val quickTileHint: String
    val tabPasskeys: String
    val showFaviconsLabel: String
    val autoLockLabel: String
    val autoLockNever: String
    val settingsTabGeneral: String
    val settingsTabSecurity: String
    val settingsTabSync: String
    val passkeyAttachLabel: String
    val passkeyCreateNewOption: String
    val passkeysSectionTitle: String
    val mergeDuplicateBtn: String
    val mergeDialogTitle: String
    val mergeDialogHint: String
    val mergedToast: String
    val copyPasswordBtn: String
    val liveTotpChipSub: String
    val healthTitle: String
    val healthCardTitle: String
    val healthCardDesc: String
    val healthOpenBtn: String
    val healthStatWeak: String
    val healthStatReused: String
    val healthStatBreached: String
    val healthAllGood: String
    val healthNoPasswords: String
    val healthIssuesSummary: String
    val hibpCheckBtn: String
    val hibpChecking: String
    val hibpPrivacyNote: String
    val hibpCleanMsg: String
    val hibpFoundPrefix: String
    val passHistoryTitle: String
    val passHistoryRestore: String
    val passHistoryRestored: String
    val genTitle: String
    val genModePassword: String
    val genModePassphrase: String
    val genLengthLabel: String
    val genWordsLabel: String
    val genUpper: String
    val genLower: String
    val genDigits: String
    val genSymbols: String
    val genNoAmbiguous: String
    val genSeparatorLabel: String
    val genSpaceSep: String
    val genCapitalize: String
    val genIncludeNumber: String
    val genCopyBtn: String
    val genCreateEntryBtn: String
    val genSessionHistoryTitle: String
    val genSessionHistoryHint: String
    val genClearHistoryBtn: String
    val genQuickToast: String
    val autofillSaveTitle: String
    val autofillUpdateTitle: String
    val autofillUpdatePrefix: String
    val autofillSaveTargetLabel: String
    val autofillSavedToast: String
    val autofillBindAppLabel: String
    val lockScreenOffLabel: String
    val lockScreenOffDesc: String
    val requireBioPasskeyLabel: String
    val requireBioPasskeyDesc: String
    val hideTotpLabel: String
    val hideTotpTapHint: String
    val changeMasterBtn: String
    val changeMasterTitle: String
    val currentMasterLabel: String
    val newMasterLabel: String
    val masterChangedToast: String
    val aliasSectionTitle: String
    val aliasProviderLabel: String
    val aliasKeyLabel: String
    val aliasGenBtn: String
    val aliasCreatedToast: String
    val customFieldsTitle: String
    val addCustomFieldBtn: String
    val customFieldNameHint: String
    val customFieldValueHint: String
    val tagsFieldLabel: String
    val autoBackupTitle: String
    val autoBackupDesc: String
    val autoBackupPickBtn: String
    val autoBackupNowBtn: String
    val autoBackupDisableBtn: String
    val autoBackupSavedToast: String
    val autoBackupOffStatus: String
    val importBtn: String
    val importTitle: String
    val importDesc: String
    val importScanGauthBtn: String
    val importFileBtn: String
    val importPasteHint: String
    val importRunBtn: String
    val swipeFavAdded: String
    val swipeFavRemoved: String
    val allowScreenshotsLabel: String
    val allowScreenshotsDesc: String
    val smartQrTitle: String
    val smartQrHint: String
    val smartQrFound2fa: String
    val smartQrUnrecognized: String
    val smartQrRescan: String
    val smartQrAttachedToast: String
    val duplicateBtn: String
    val copySuffix: String
    val duplicatedToast: String
    val clipboardClearLabel: String
    val urlMatchModeLabel: String
    val urlMatchBase: String
    val urlMatchHost: String
    val urlMatchExact: String
    val urlMatchNever: String
    val emptyTrashBtn: String
    val emptyTrashConfirm: String
    val trashEmptiedToast: String
    val backupReminderTitle: String
    val backupReminderDesc: String
    val backupReminderAction: String
    val plainExportBtn: String
    val plainExportTitle: String
    val plainExportWarn: String
    val exportCsvBtn: String
    val exportJsonBtn: String
    val exportedToast: String
    val emergencySheetBtn: String
    val emergencySheetDesc: String
    val sortRecent: String
    val sortName: String
    val sortUpdated: String
    val compactCardsLabel: String
    val favoritesStripLabel: String
    val ctxCopyLogin: String
    val ctxCopyPass: String
    val ctxCopy2fa: String
    val ctxMoveTrash: String
    val show2faQrBtn: String
    val show2faQrTitle: String
    val show2faQrWarn: String
    val confirmIdentityTitle: String
    val syncPresetGithub: String
    val syncPresetCustom: String
    val syncGistIdLabel: String
    val syncGistTokenLabel: String
    val syncGistCreateTokenBtn: String
    val syncGistHint: String
    val quickQrLabel: String
    val quickGenLabel: String
    val quickHealthLabel: String
    val quickSyncLabel: String
    val syncSection: String
    val syncPresetLabel: String
    val syncOff: String
    val syncUrlLabel: String
    val syncUserLabel: String
    val syncPassLabel: String
    val syncAutoLabel: String
    val syncSaveBtn: String
    val syncNowBtn: String
    val syncNever: String
    val syncRunning: String
    val syncNeedPass: String
    val syncDone: String
    val p2pSection: String
    val p2pDesc: String
    val p2pSendBtn: String
    val p2pRecvBtn: String
    val p2pSendTitle: String
    val p2pRecvTitle: String
    val p2pCopyCode: String
    val p2pScanCamera: String
    val p2pPasteHint: String
    val p2pRemotePassHint: String
    val p2pMergeBtn: String
    val p2pPasteClipboardBtn: String
    val p2pMissingPrefix: String
    val p2pReadyToMerge: String
    val dataSection: String
    val exportBackupBtn: String
    val smartMergeFileBtn: String
    val trashBtn: String
    val trashEmpty: String
    val restoreBtn: String
    val deleteForeverBtn: String
    val wipeVaultBtn: String
    val wipeConfirm: String
    val secSuffix: String
    val langPickerTitle: String
    val langSearchHint: String
    val setupGistBtn: String
    val setupGistTitle: String
    val setupGistScanBtn: String
    val setupGistTokenHint: String
    val setupGistConnectBtn: String
    val pairDeviceBtn: String
    val pairDeviceTitle: String
    val pairDeviceHint: String
    val pairCopyCodeBtn: String
    val pairCodeCopiedToast: String
    val pairCodeAppliedToast: String
    val saltAlignedToast: String
    val saltAlignedBioToast: String
    val kdfLabel: String
    val kdfUpgradeBtn: String
    val kdfUpgradeTitle: String
    val kdfUpgradeDesc: String
    val kdfUpgradedToast: String
    val kdfUpgradedBioToast: String
    val tabCards: String
    val typeCard: String
    val otpTypeLabel: String
    val hotpCounterLabel: String
    val hotpNextBtn: String
    val hotpAdvancedToast: String
    val cardHolderLabel: String
    val cardNumberLabel: String
    val cardExpiryLabel: String
    val cardExpMonthLabel: String
    val cardExpYearLabel: String
    val cardCvvLabel: String
    val cardPinLabel: String
    val cardValidLuhn: String
    val cardInvalidLuhn: String
    val attachmentsTitle: String
    val attachFileBtn: String
    val attachmentSingleLabel: String
    val downloadAttachmentBtn: String
    val storageCardTitle: String
    val attachmentAddedToast: String
    val attachmentSavedToast: String
    val attachmentTooLargeToast: String
    val attachmentQuotaExceededToast: String
    val tabIdentity: String
    val typeIdentity: String
    val idFullNameLabel: String
    val idEmailLabel: String
    val idPhoneLabel: String
    val idCompanyLabel: String
    val idAddressLabel: String
    val idCityLabel: String
    val idPostalLabel: String
    val idCountryLabel: String
    val idNumberLabel: String
    val verifyBackupBtn: String
    val verifyBackupTitle: String
    val verifyBackupDesc: String
    val verifyBackupRunBtn: String
    val verifyBackupValid: String
    val verifyBackupBadPass: String
    val verifyBackupInvalidFile: String
    val quickCopyTitle: String
    val tileSubUnlocked: String
    val tileSubLocked: String
    val afChooseEntry: String
    val afOtherEntries: String
    val pkSaveDesc: String
    val smartQrGithubConfirmTitle: String
    val smartQrGithubConfirmWarn: String
    val smartQrGithubNewGist: String
    val smartQrGithubConfirmBtn: String

    companion object {
        val SUPPORTED_LANGUAGES: List<LanguageOption> = listOf(
            LanguageOption("en", "English", "English"),
            LanguageOption("ru", "Русский", "Russian"),
            LanguageOption("de", "Deutsch", "German"),
            LanguageOption("es", "Español", "Spanish"),
            LanguageOption("fr", "Français", "French"),
            LanguageOption("it", "Italiano", "Italian"),
            LanguageOption("pt_BR", "Português (Brasil)", "Portuguese Brazil"),
            LanguageOption("pt_PT", "Português (Portugal)", "Portuguese Portugal"),
            LanguageOption("zh_CN", "简体中文", "Chinese Simplified"),
            LanguageOption("zh_TW", "繁體中文", "Chinese Traditional"),
            LanguageOption("ja", "日本語", "Japanese"),
            LanguageOption("ko", "한국어", "Korean"),
            LanguageOption("tr", "Türkçe", "Turkish"),
            LanguageOption("pl", "Polski", "Polish"),
            LanguageOption("uk", "Українська", "Ukrainian"),
            LanguageOption("vi", "Tiếng Việt", "Vietnamese"),
            LanguageOption("id", "Bahasa Indonesia", "Indonesian"),
            LanguageOption("nl", "Nederlands", "Dutch"),
            LanguageOption("th", "ไทย", "Thai"),
            LanguageOption("hi", "हिन्दी", "Hindi"),
            LanguageOption("ar", "العربية", "Arabic"),
            LanguageOption("cs", "Čeština", "Czech"),
            LanguageOption("ro", "Română", "Romanian"),
            LanguageOption("sv", "Svenska", "Swedish")
        )

        private val RTL_CODES = setOf("ar", "he", "fa", "ur")
        private val SUPPORTED_CODE_MAP = SUPPORTED_LANGUAGES.associateBy { it.code.lowercase() }
        private val cache = ConcurrentHashMap<String, AppStrings>()

        @Volatile
        private var appContext: Context? = null

        fun init(context: Context) {
            appContext = context.applicationContext
        }

        val RU: AppStrings = object : AppStrings {

            override val setupTitle: String = "Создать хранилище"
            override val setupSubtitle: String = "Мастер-пароль шифрует базу локально (AES-256-GCM, 600 000 итераций). Совместимо с расширением SovKey на ПК."
            override val masterPassword: String = "Мастер-пароль (от 8 символов)"
            override val confirmPassword: String = "Повторите мастер-пароль"
            override val createAndOpen: String = "Создать и открыть"
            override val restoreBackup: String = "Восстановить из бэкапа (.json / .skdb)"
            override val unlockTitle: String = "SovKey заблокирован"
            override val unlockSubtitle: String = "Введите мастер-пароль или используйте отпечаток пальца."
            override val unlockBtn: String = "Разблокировать"
            override val unlockBioBtn: String = "Войти по отпечатку"
            override val wrongPassword: String = "Неверный мастер-пароль"
            override val min8Chars: String = "Минимум 8 символов"
            override val passMismatch: String = "Пароли не совпадают"
            override val cooldownWait: String = "Подождите"
            override val searchHint: String = "Поиск по сайту, названию или логину..."
            override val tabAll: String = "Все"
            override val tabTotp: String = "2FA"
            override val tabNotes: String = "Заметки"
            override val emptyVault: String = "В хранилище пусто. Нажмите +, подключите GitHub Gist / WebDAV или примите базу по QR с ПК."
            override val emptySearch: String = "Ничего не найдено"
            override val untitled: String = "Без названия"
            override val noLogin: String = "Без логина"
            override val newEntry: String = "Новая запись"
            override val editEntry: String = "Редактировать"
            override val typeLogin: String = "Логин"
            override val typeNote: String = "Заметка"
            override val fieldName: String = "Название"
            override val fieldUrl: String = "Домены / URL (по одному в строке)"
            override val fieldSso: String = "Способ входа"
            override val ssoStandard: String = "Пароль / Обычный"
            override val fieldLogin: String = "Логин / Email"
            override val fieldPassword: String = "Пароль"
            override val fieldTotp: String = "Секретный ключ 2FA (Base32 или otpauth://)"
            override val fieldNotes: String = "Заметка / Резервные коды"
            override val generateBtn: String = "Пароль"
            override val passphraseBtn: String = "Фраза"
            override val scanQrBtn: String = "QR"
            override val saveBtn: String = "Сохранить"
            override val deleteBtn: String = "В корзину"
            override val cancel: String = "Отмена"
            override val close: String = "Закрыть"
            override val copied: String = "Скопировано"
            override val saved: String = "Сохранено"
            override val movedToTrash: String = "Перемещено в корзину (30 дней)"
            override val restored: String = "Восстановлено"
            override val strengthWeak: String = "Слабый"
            override val strengthFair: String = "Средний"
            override val strengthGood: String = "Хороший"
            override val strengthStrong: String = "Надёжный"
            override val reusedTag: String = "Повтор"
            override val breachedTag: String = "Утечка"
            override val sharedWith: String = "Совпадает с:"
            override val signInWith: String = "Вход через"
            override val settingsTitle: String = "Настройки и синхронизация"
            override val appearanceSection: String = "Оформление и язык"
            override val themeLabel: String = "Тема"
            override val themeAuto: String = "Системная"
            override val themeDark: String = "Тёмная"
            override val themeLight: String = "Светлая"
            override val languageLabel: String = "Язык"
            override val langAuto: String = "Авто"
            override val securitySection: String = "Безопасность и отпечаток"
            override val bioTitle: String = "Вход по отпечатку пальца"
            override val bioEnable: String = "Включить отпечаток"
            override val bioDisable: String = "Отключить"
            override val bioEnabledMsg: String = "Отпечаток привязан (Android Keystore)"
            override val autofillSection: String = "Автозаполнение и ключи доступа (Passkey)"
            override val autofillDesc: String = "Включите SovKey в настройках Android, чтобы подставлять пароли в приложения бирж, банков и браузеры."
            override val openAutofillSettings: String = "Настроить автозаполнение"
            override val autoCopyTotpLabel: String = "Автокопировать 2FA-код после подстановки входа"
            override val browserAutofillHint: String = "Совет для Brave/Chrome: в настройках браузера выберите «Сервисы автозаполнения → Другой сервис», чтобы 2FA и пароли появлялись прямо над клавиатурой."
            override val totpCopiedToast: String = "2FA скопирован:"
            override val autofillPickTotpHint: String = "Выберите аккаунт для подстановки 2FA-кода"
            override val passkeySaveTitle: String = "Сохранить ключ доступа (Passkey)?"
            override val openPasskeySettingsBtn: String = "Включить ключи доступа (Passkey) в Android"
            override val addQuickTileBtn: String = "Добавить плитку SovKey в шторку"
            override val quickTileAddedMsg: String = "Плитка SovKey добавлена в верхнюю шторку!"
            override val quickTileHint: String = "Плитка в шторке позволяет за 1 свайп копировать логин, пароль и 2FA в приложения вроде RedotPay, где не работает системный Autofill."
            override val tabPasskeys: String = "Passkey"
            override val showFaviconsLabel: String = "Иконки сайтов (кэшируются локально)"
            override val autoLockLabel: String = "Автоблокировка (мин)"
            override val autoLockNever: String = "Выкл."
            override val settingsTabGeneral: String = "Общие"
            override val settingsTabSecurity: String = "Защита"
            override val settingsTabSync: String = "Синхр."
            override val passkeyAttachLabel: String = "Привязать к записи"
            override val passkeyCreateNewOption: String = "+ Создать новую запись"
            override val passkeysSectionTitle: String = "Ключи доступа (Passkey)"
            override val mergeDuplicateBtn: String = "Объединить дубликат"
            override val mergeDialogTitle: String = "Объединить с другой записью"
            override val mergeDialogHint: String = "Выберите дубликат — его Passkey, 2FA, пароль и заметки перенесутся в эту карточку."
            override val mergedToast: String = "Записи объединены!"
            override val copyPasswordBtn: String = "Копировать пароль"
            override val liveTotpChipSub: String = "Свежий код 2FA"
            override val healthTitle: String = "Здоровье паролей"
            override val healthCardTitle: String = "Здоровье паролей и утечки (HIBP)"
            override val healthCardDesc: String = "Поиск слабых, повторяющихся и утёкших паролей (анонимно через k-Anonymity)."
            override val healthOpenBtn: String = "Открыть проверку паролей"
            override val healthStatWeak: String = "Слабые"
            override val healthStatReused: String = "Повторы"
            override val healthStatBreached: String = "Утечки"
            override val healthAllGood: String = "Все пароли выглядят надёжно!"
            override val healthNoPasswords: String = "Нет сохранённых паролей для проверки."
            override val healthIssuesSummary: String = "Найдено проблем:"
            override val hibpCheckBtn: String = "Проверить утечки (HIBP)"
            override val hibpChecking: String = "Проверка по базе утечек..."
            override val hibpPrivacyNote: String = "Приватность: на сервер HIBP отправляются только первые 5 символов SHA-1 хеша (k-Anonymity). Сами пароли никогда не покидают телефон."
            override val hibpCleanMsg: String = "Утечек не найдено!"
            override val hibpFoundPrefix: String = "Найдено утёкших паролей:"
            override val passHistoryTitle: String = "История паролей"
            override val passHistoryRestore: String = "Восстановить"
            override val passHistoryRestored: String = "Предыдущий пароль восстановлен"
            override val genTitle: String = "Генератор паролей"
            override val genModePassword: String = "Пароль"
            override val genModePassphrase: String = "Фраза"
            override val genLengthLabel: String = "Длина"
            override val genWordsLabel: String = "Количество слов"
            override val genUpper: String = "A–Z"
            override val genLower: String = "a–z"
            override val genDigits: String = "0–9"
            override val genSymbols: String = "!@#"
            override val genNoAmbiguous: String = "Исключать похожие (0/O, 1/l/I)"
            override val genSeparatorLabel: String = "Разделитель"
            override val genSpaceSep: String = "Пробел"
            override val genCapitalize: String = "С заглавной буквы"
            override val genIncludeNumber: String = "Добавить число"
            override val genCopyBtn: String = "Копировать"
            override val genCreateEntryBtn: String = "Создать запись с этим паролем"
            override val genSessionHistoryTitle: String = "Недавние (только в памяти)"
            override val genSessionHistoryHint: String = "Очищаются автоматически при блокировке SovKey."
            override val genClearHistoryBtn: String = "Очистить"
            override val genQuickToast: String = "Новый пароль скопирован"
            override val autofillSaveTitle: String = "Сохранить в SovKey?"
            override val autofillUpdateTitle: String = "Обновить пароль в SovKey?"
            override val autofillUpdatePrefix: String = "Обновить"
            override val autofillSaveTargetLabel: String = "Действие"
            override val autofillSavedToast: String = "Сохранено в SovKey!"
            override val autofillBindAppLabel: String = "Привязать к приложению"
            override val lockScreenOffLabel: String = "Блокировать при выключении экрана"
            override val lockScreenOffDesc: String = "Выкл. по умолчанию: база остаётся открытой до истечения таймера автоблокировки."
            override val requireBioPasskeyLabel: String = "Отпечаток при каждом входе по Passkey"
            override val requireBioPasskeyDesc: String = "Запрашивать биометрию перед подписью Passkey, даже если база уже разблокирована."
            override val hideTotpLabel: String = "Скрывать 2FA-коды точками до нажатия"
            override val hideTotpTapHint: String = "Нажмите, чтобы показать"
            override val changeMasterBtn: String = "Сменить мастер-пароль"
            override val changeMasterTitle: String = "Смена мастер-пароля"
            override val currentMasterLabel: String = "Текущий мастер-пароль"
            override val newMasterLabel: String = "Новый мастер-пароль (мин. 8)"
            override val masterChangedToast: String = "Мастер-пароль успешно изменён!"
            override val aliasSectionTitle: String = "Email-алиасы (SimpleLogin / Addy.io)"
            override val aliasProviderLabel: String = "Сервис алиасов"
            override val aliasKeyLabel: String = "API-ключ"
            override val aliasGenBtn: String = "Создать алиас"
            override val aliasCreatedToast: String = "Email-алиас создан и скопирован!"
            override val customFieldsTitle: String = "Дополнительные поля"
            override val addCustomFieldBtn: String = "+ Добавить поле"
            override val customFieldNameHint: String = "Название (PIN, UID...)"
            override val customFieldValueHint: String = "Значение"
            override val tagsFieldLabel: String = "Теги (через запятую)"
            override val autoBackupTitle: String = "Автоматический локальный бэкап (.skdb)"
            override val autoBackupDesc: String = "После каждого изменения тихо сохраняет зашифрованную копию sovkey-auto-backup.skdb в выбранную папку."
            override val autoBackupPickBtn: String = "Выбрать папку"
            override val autoBackupNowBtn: String = "Сохранить сейчас"
            override val autoBackupDisableBtn: String = "Отключить"
            override val autoBackupSavedToast: String = "Локальный бэкап обновлён!"
            override val autoBackupOffStatus: String = "Не настроен"
            override val importBtn: String = "Импорт (Google Auth / CSV / JSON)"
            override val importTitle: String = "Импорт данных"
            override val importDesc: String = "Перенос 2FA по QR из Google Authenticator (otpauth-migration://) или импорт файлов CSV / Bitwarden JSON."
            override val importScanGauthBtn: String = "Сканировать QR Google Auth"
            override val importFileBtn: String = "Выбрать файл CSV / JSON"
            override val importPasteHint: String = "Вставьте ссылку otpauth-migration:// или otpauth://"
            override val importRunBtn: String = "Импортировать"
            override val swipeFavAdded: String = "Добавлено в избранное"
            override val swipeFavRemoved: String = "Убрано из избранного"
            override val allowScreenshotsLabel: String = "Разрешить скриншоты"
            override val allowScreenshotsDesc: String = "По умолчанию выкл. (FLAG_SECURE защищает пароли от скриншотов и скрывает экран в списке недавних). Включайте только при необходимости."
            override val smartQrTitle: String = "Умный QR-сканер"
            override val smartQrHint: String = "Наведите камеру на QR синхронизации SovKey с ПК, 2FA-код (otpauth://) или экспорт Google Authenticator."
            override val smartQrFound2fa: String = "Обнаружен 2FA-код (TOTP)"
            override val smartQrUnrecognized: String = "Неизвестный формат QR. Поддерживаются SovKey Sync, 2FA и Google Auth."
            override val smartQrRescan: String = "Сканировать снова"
            override val smartQrAttachedToast: String = "2FA-код успешно привязан!"
            override val duplicateBtn: String = "Дублировать"
            override val copySuffix: String = "(копия)"
            override val duplicatedToast: String = "Создана копия записи"
            override val clipboardClearLabel: String = "Автоочистка буфера обмена"
            override val urlMatchModeLabel: String = "Совпадение URL"
            override val urlMatchBase: String = "Базовый домен (по умолчанию)"
            override val urlMatchHost: String = "Точный хост (поддомен)"
            override val urlMatchExact: String = "Точный URL"
            override val urlMatchNever: String = "Никогда не подставлять"
            override val emptyTrashBtn: String = "Очистить корзину"
            override val emptyTrashConfirm: String = "Удалить все записи из корзины безвозвратно?"
            override val trashEmptiedToast: String = "Корзина очищена"
            override val backupReminderTitle: String = "Пора сделать резервную копию"
            override val backupReminderDesc: String = "Давно не было бэкапа или облачной синхронизации. Сохраните зашифрованный файл .skdb на случай утери телефона."
            override val backupReminderAction: String = "Сохранить бэкап"
            override val plainExportBtn: String = "Экспорт CSV / JSON (без шифрования)"
            override val plainExportTitle: String = "Открытый экспорт данных"
            override val plainExportWarn: String = "Внимание: файл CSV или JSON не зашифрован! Подтвердите мастер-пароль для экспорта и удалите файл после переноса."
            override val exportCsvBtn: String = "Сохранить CSV"
            override val exportJsonBtn: String = "Сохранить JSON"
            override val exportedToast: String = "Экспорт завершён!"
            override val emergencySheetBtn: String = "Памятка восстановления (PDF / Печать)"
            override val emergencySheetDesc: String = "Печатный бланк с полями для записи мастер-пароля от руки (секреты в PDF не попадают)."
            override val sortRecent: String = "Частые"
            override val sortName: String = "А–Я"
            override val sortUpdated: String = "Новые"
            override val compactCardsLabel: String = "Компактные карточки списка"
            override val favoritesStripLabel: String = "Полоска избранного под поиском"
            override val ctxCopyLogin: String = "Копировать логин"
            override val ctxCopyPass: String = "Копировать пароль"
            override val ctxCopy2fa: String = "Копировать 2FA"
            override val ctxMoveTrash: String = "В корзину"
            override val show2faQrBtn: String = "Показать QR-код 2FA"
            override val show2faQrTitle: String = "QR-код 2FA (TOTP)"
            override val show2faQrWarn: String = "Не показывайте этот QR посторонним — любой, кто его отсканирует, получит доступ к вашим 2FA-кодам."
            override val confirmIdentityTitle: String = "Подтвердите доступ"
            override val syncPresetGithub: String = "GitHub Gist (Бесплатно и надёжно)"
            override val syncPresetCustom: String = "Свой адрес WebDAV"
            override val syncGistIdLabel: String = "Gist ID (необязательно — создастся сам)"
            override val syncGistTokenLabel: String = "GitHub Token (только право gist)"
            override val syncGistCreateTokenBtn: String = "Создать токен на GitHub (gist) ↗"
            override val syncGistHint: String = "Бесплатно и без ограничений WebDAV. Создайте токен с одной галочкой «gist» и вставьте ниже — база шифруется локально (AES-256-GCM)."
            override val quickQrLabel: String = "QR-сканер"
            override val quickGenLabel: String = "Генератор"
            override val quickHealthLabel: String = "Аудит"
            override val quickSyncLabel: String = "Синхр."
            override val syncSection: String = "Облачная синхронизация"
            override val syncPresetLabel: String = "Сервис облака"
            override val syncOff: String = "Выкл."
            override val syncUrlLabel: String = "URL файла WebDAV"
            override val syncUserLabel: String = "Логин / Email"
            override val syncPassLabel: String = "Пароль приложения"
            override val syncAutoLabel: String = "Автосинхронизация при входе и правках"
            override val syncSaveBtn: String = "Сохранить"
            override val syncNowBtn: String = "Синхронизировать"
            override val syncNever: String = "Ещё не синхронизировано"
            override val syncRunning: String = "Синхронизация..."
            override val syncNeedPass: String = "Введите мастер-пароль облачной базы (нужно 1 раз):"
            override val syncDone: String = "Синхронизировано!"
            override val p2pSection: String = "Прямой обмен с ПК (без облаков)"
            override val p2pDesc: String = "Сканируйте QR из расширения SovKey (Настройки → Синхр. → Отправить по QR) или передайте базу обратно на ПК."
            override val p2pSendBtn: String = "Отправить по QR"
            override val p2pRecvBtn: String = "Принять по QR / коду"
            override val p2pSendTitle: String = "Отправка базы на ПК"
            override val p2pRecvTitle: String = "Приём и слияние базы"
            override val p2pCopyCode: String = "Копировать код VK1"
            override val p2pScanCamera: String = "Сканировать QR камерой"
            override val p2pPasteHint: String = "Или вставьте код VK1:... сюда"
            override val p2pRemotePassHint: String = "Мастер-пароль базы с ПК (если другая соль)"
            override val p2pMergeBtn: String = "Объединить с базой"
            override val p2pPasteClipboardBtn: String = "Вставить из буфера (быстро)"
            override val p2pMissingPrefix: String = "Не хватает:"
            override val p2pReadyToMerge: String = "Все части получены! Нажмите «Объединить»."
            override val dataSection: String = "Бэкап и корзина"
            override val exportBackupBtn: String = "Сохранить бэкап (.skdb)"
            override val smartMergeFileBtn: String = "Умное слияние из файла"
            override val trashBtn: String = "Корзина (30 дней)"
            override val trashEmpty: String = "Корзина пуста"
            override val restoreBtn: String = "Восстановить"
            override val deleteForeverBtn: String = "Удалить"
            override val wipeVaultBtn: String = "Сбросить хранилище"
            override val wipeConfirm: String = "Удалить ВСЕ локальные данные SovKey с этого телефона?"
            override val secSuffix: String = "с"
            override val langPickerTitle: String = "Выбор языка"
            override val langSearchHint: String = "Поиск языка..."
            override val setupGistBtn: String = "Войти через GitHub Gist"
            override val setupGistTitle: String = "Вход через GitHub Gist"
            override val setupGistScanBtn: String = "Сканировать QR привязки"
            override val setupGistTokenHint: String = "GitHub токен (ghp_...) или код SKGH:..."
            override val setupGistConnectBtn: String = "Загрузить и войти"
            override val pairDeviceBtn: String = "Привязать 2-е устройство (QR / код)"
            override val pairDeviceTitle: String = "Привязка 2-го устройства (GitHub Gist)"
            override val pairDeviceHint: String = "Отсканируйте QR или скопируйте код на втором устройстве. Внутри только gist-токен (без мастер-пароля)."
            override val pairCopyCodeBtn: String = "Копировать код привязки"
            override val pairCodeCopiedToast: String = "Код привязки скопирован!"
            override val pairCodeAppliedToast: String = "Код привязки подставлен!"
            override val saltAlignedToast: String = "Ключ и соль синхронизации выровнены!"
            override val saltAlignedBioToast: String = "Ключи синхронизации выровнены! Включите отпечаток заново в «Безопасность»."
            override val kdfLabel: String = "Шифрование (KDF)"
            override val kdfUpgradeBtn: String = "Обновить до Argon2id (v2)"
            override val kdfUpgradeTitle: String = "Обновление шифрования (Argon2id v2)"
            override val kdfUpgradeDesc: String = "Перешифровывает базу алгоритмом Argon2id (64 МБ, 3 итерации) для усиленной защиты от подбора на GPU."
            override val kdfUpgradedToast: String = "База обновлена до Argon2id (v2)!"
            override val kdfUpgradedBioToast: String = "Обновлено до Argon2id (v2)! Включите отпечаток заново."
            override val tabCards: String = "Карты"
            override val typeCard: String = "Банк. карта"
            override val otpTypeLabel: String = "Тип 2FA"
            override val hotpCounterLabel: String = "Счётчик"
            override val hotpNextBtn: String = "Следующий ↻"
            override val hotpAdvancedToast: String = "Счётчик HOTP обновлён"
            override val cardHolderLabel: String = "Владелец карты"
            override val cardNumberLabel: String = "Номер карты"
            override val cardExpiryLabel: String = "Срок действия"
            override val cardExpMonthLabel: String = "Месяц (MM)"
            override val cardExpYearLabel: String = "Год (YY)"
            override val cardCvvLabel: String = "CVV / CVC"
            override val cardPinLabel: String = "PIN (необязательно)"
            override val cardValidLuhn: String = "Номер корректен (Luhn ✓)"
            override val cardInvalidLuhn: String = "Проверьте номер карты"
            override val attachmentsTitle: String = "Зашифрованные файлы (до 1 МБ)"
            override val attachFileBtn: String = "Прикрепить файл"
            override val attachmentSingleLabel: String = "Файл"
            override val downloadAttachmentBtn: String = "Сохранить файл"
            override val storageCardTitle: String = "Хранилище вложений"
            override val attachmentAddedToast: String = "Файл прикреплён"
            override val attachmentSavedToast: String = "Файл расшифрован и сохранён"
            override val attachmentTooLargeToast: String = "Файл больше лимита 1 МБ"
            override val attachmentQuotaExceededToast: String = "Превышен общий лимит вложений (5 МБ)"
            override val tabIdentity: String = "Личность"
            override val typeIdentity: String = "Личность"
            override val idFullNameLabel: String = "ФИО"
            override val idEmailLabel: String = "Email"
            override val idPhoneLabel: String = "Телефон"
            override val idCompanyLabel: String = "Организация"
            override val idAddressLabel: String = "Адрес (улица, дом)"
            override val idCityLabel: String = "Город"
            override val idPostalLabel: String = "Почтовый индекс"
            override val idCountryLabel: String = "Страна"
            override val idNumberLabel: String = "Паспорт / Номер документа"
            override val verifyBackupBtn: String = "Проверить бэкап"
            override val verifyBackupTitle: String = "Проверка бэкапа (без изменения базы)"
            override val verifyBackupDesc: String = "Проверяет расшифровку файла .skdb / .vkdb в памяти, не затрагивая вашу текущую базу."
            override val verifyBackupRunBtn: String = "Проверить файл"
            override val verifyBackupValid: String = "Бэкап исправен"
            override val verifyBackupBadPass: String = "Неверный мастер-пароль для этого файла бэкапа"
            override val verifyBackupInvalidFile: String = "Файл не является корректным бэкапом SovKey (.skdb / .vkdb)"
            override val quickCopyTitle: String = "Быстрое копирование"
            override val tileSubUnlocked: String = "2FA / Пароли"
            override val tileSubLocked: String = "Открыть"
            override val afChooseEntry: String = "Выбрать запись..."
            override val afOtherEntries: String = "Другие записи..."
            override val pkSaveDesc: String = "Сохранить Passkey в SovKey"
            override val smartQrGithubConfirmTitle: String = "Подключить GitHub Gist синхронизацию?"
            override val smartQrGithubConfirmWarn: String = "Внимание: текущие настройки облачной синхронизации будут заменены, а база будет синхронизирована с указанным GitHub Gist. Подтверждайте только если вы сами создали этот QR-код."
            override val smartQrGithubNewGist: String = "Новый секретный Gist (создастся автоматически)"
            override val smartQrGithubConfirmBtn: String = "Подтвердить и синхронизировать"
        }

        val EN: AppStrings = object : AppStrings {

            override val setupTitle: String = "Create Vault"
            override val setupSubtitle: String = "Your master password encrypts data locally (AES-256-GCM, 600k iterations). 100% compatible with SovKey desktop extension."
            override val masterPassword: String = "Master password (min 8 chars)"
            override val confirmPassword: String = "Repeat master password"
            override val createAndOpen: String = "Create & Open"
            override val restoreBackup: String = "Restore from backup (.json / .skdb)"
            override val unlockTitle: String = "SovKey is Locked"
            override val unlockSubtitle: String = "Enter your master password or use your fingerprint."
            override val unlockBtn: String = "Unlock"
            override val unlockBioBtn: String = "Unlock with Fingerprint"
            override val wrongPassword: String = "Incorrect master password"
            override val min8Chars: String = "Minimum 8 characters"
            override val passMismatch: String = "Passwords do not match"
            override val cooldownWait: String = "Wait"
            override val searchHint: String = "Search by site, name, or login..."
            override val tabAll: String = "All"
            override val tabTotp: String = "2FA"
            override val tabNotes: String = "Notes"
            override val emptyVault: String = "Your vault is empty. Tap +, connect GitHub Gist / WebDAV, or scan QR from PC."
            override val emptySearch: String = "Nothing found"
            override val untitled: String = "Untitled"
            override val noLogin: String = "No login"
            override val newEntry: String = "New Entry"
            override val editEntry: String = "Edit Entry"
            override val typeLogin: String = "Login"
            override val typeNote: String = "Secure Note"
            override val fieldName: String = "Name"
            override val fieldUrl: String = "Domains / URLs (one per line)"
            override val fieldSso: String = "Sign-in method"
            override val ssoStandard: String = "Password / Standard"
            override val fieldLogin: String = "Login / Email"
            override val fieldPassword: String = "Password"
            override val fieldTotp: String = "2FA Secret (Base32 or otpauth://)"
            override val fieldNotes: String = "Notes / Backup codes"
            override val generateBtn: String = "Password"
            override val passphraseBtn: String = "Phrase"
            override val scanQrBtn: String = "QR"
            override val saveBtn: String = "Save"
            override val deleteBtn: String = "Trash"
            override val cancel: String = "Cancel"
            override val close: String = "Close"
            override val copied: String = "Copied"
            override val saved: String = "Saved"
            override val movedToTrash: String = "Moved to Trash (30 days)"
            override val restored: String = "Restored"
            override val strengthWeak: String = "Weak"
            override val strengthFair: String = "Fair"
            override val strengthGood: String = "Good"
            override val strengthStrong: String = "Strong"
            override val reusedTag: String = "Reused"
            override val breachedTag: String = "Breached"
            override val sharedWith: String = "Same as:"
            override val signInWith: String = "Sign in with"
            override val settingsTitle: String = "Settings & Sync"
            override val appearanceSection: String = "Appearance & Language"
            override val themeLabel: String = "Theme"
            override val themeAuto: String = "System"
            override val themeDark: String = "Dark"
            override val themeLight: String = "Light"
            override val languageLabel: String = "Language"
            override val langAuto: String = "Auto"
            override val securitySection: String = "Security & Biometrics"
            override val bioTitle: String = "Fingerprint Unlock"
            override val bioEnable: String = "Enable Fingerprint"
            override val bioDisable: String = "Disable"
            override val bioEnabledMsg: String = "Fingerprint linked (Android Keystore)"
            override val autofillSection: String = "Autofill & Passkeys (Android 14/15)"
            override val autofillDesc: String = "Enable SovKey in Android settings to autofill logins in exchanges, banks, and browsers."
            override val openAutofillSettings: String = "Configure Autofill"
            override val autoCopyTotpLabel: String = "Auto-copy 2FA code after login fill"
            override val browserAutofillHint: String = "Tip for Brave/Chrome: in browser Settings → Autofill Services, pick 'Autofill using another service' so 2FA & logins appear directly above your keyboard."
            override val totpCopiedToast: String = "2FA copied:"
            override val autofillPickTotpHint: String = "Choose entry to fill 2FA code"
            override val passkeySaveTitle: String = "Save Passkey in SovKey?"
            override val openPasskeySettingsBtn: String = "Enable Passkeys (Android 14/15)"
            override val addQuickTileBtn: String = "Add SovKey Tile to Quick Settings"
            override val quickTileAddedMsg: String = "SovKey tile added to Quick Settings!"
            override val quickTileHint: String = "The Quick Settings tile lets you 1-tap copy logins, passwords, and live 2FA into apps like RedotPay that do not trigger Autofill."
            override val tabPasskeys: String = "Passkey"
            override val showFaviconsLabel: String = "Website icons (cached locally)"
            override val autoLockLabel: String = "Auto-lock (min)"
            override val autoLockNever: String = "Off"
            override val settingsTabGeneral: String = "General"
            override val settingsTabSecurity: String = "Security"
            override val settingsTabSync: String = "Sync"
            override val passkeyAttachLabel: String = "Attach to entry"
            override val passkeyCreateNewOption: String = "+ Create new entry"
            override val passkeysSectionTitle: String = "Passkeys"
            override val mergeDuplicateBtn: String = "Merge duplicate"
            override val mergeDialogTitle: String = "Merge with another entry"
            override val mergeDialogHint: String = "Select a duplicate — its Passkeys, 2FA, password, and notes will be merged into this card."
            override val mergedToast: String = "Entries merged!"
            override val copyPasswordBtn: String = "Copy Password"
            override val liveTotpChipSub: String = "Fresh 2FA code"
            override val healthTitle: String = "Password Health"
            override val healthCardTitle: String = "Password Health & Breaches (HIBP)"
            override val healthCardDesc: String = "Find weak, reused, and leaked passwords (private k-Anonymity check)."
            override val healthOpenBtn: String = "Open Password Health"
            override val healthStatWeak: String = "Weak"
            override val healthStatReused: String = "Reused"
            override val healthStatBreached: String = "Breached"
            override val healthAllGood: String = "All passwords look strong!"
            override val healthNoPasswords: String = "No saved passwords to analyze."
            override val healthIssuesSummary: String = "Issues found:"
            override val hibpCheckBtn: String = "Check Breaches (HIBP)"
            override val hibpChecking: String = "Checking breach database..."
            override val hibpPrivacyNote: String = "Privacy: only the first 5 characters of each SHA-1 hash are sent (k-Anonymity). Plaintext passwords never leave your phone."
            override val hibpCleanMsg: String = "No breached passwords found!"
            override val hibpFoundPrefix: String = "Breached passwords found:"
            override val passHistoryTitle: String = "Password History"
            override val passHistoryRestore: String = "Restore"
            override val passHistoryRestored: String = "Previous password restored"
            override val genTitle: String = "Password Generator"
            override val genModePassword: String = "Password"
            override val genModePassphrase: String = "Passphrase"
            override val genLengthLabel: String = "Length"
            override val genWordsLabel: String = "Words"
            override val genUpper: String = "A–Z"
            override val genLower: String = "a–z"
            override val genDigits: String = "0–9"
            override val genSymbols: String = "!@#"
            override val genNoAmbiguous: String = "Exclude ambiguous (0/O, 1/l/I)"
            override val genSeparatorLabel: String = "Separator"
            override val genSpaceSep: String = "Space"
            override val genCapitalize: String = "Capitalize words"
            override val genIncludeNumber: String = "Include number"
            override val genCopyBtn: String = "Copy"
            override val genCreateEntryBtn: String = "Create entry with this password"
            override val genSessionHistoryTitle: String = "Recent (RAM-only)"
            override val genSessionHistoryHint: String = "Automatically wiped when SovKey locks."
            override val genClearHistoryBtn: String = "Clear"
            override val genQuickToast: String = "Generated password copied"
            override val autofillSaveTitle: String = "Save to SovKey?"
            override val autofillUpdateTitle: String = "Update password in SovKey?"
            override val autofillUpdatePrefix: String = "Update"
            override val autofillSaveTargetLabel: String = "Action"
            override val autofillSavedToast: String = "Saved to SovKey!"
            override val autofillBindAppLabel: String = "Link to app"
            override val lockScreenOffLabel: String = "Lock when screen turns off"
            override val lockScreenOffDesc: String = "Off by default: vault stays unlocked until the auto-lock timer expires."
            override val requireBioPasskeyLabel: String = "Require biometrics on every Passkey"
            override val requireBioPasskeyDesc: String = "Prompt fingerprint before signing Passkey even when vault is already unlocked."
            override val hideTotpLabel: String = "Hide 2FA codes until tapped (Privacy mode)"
            override val hideTotpTapHint: String = "Tap to reveal"
            override val changeMasterBtn: String = "Change Master Password"
            override val changeMasterTitle: String = "Change Master Password"
            override val currentMasterLabel: String = "Current master password"
            override val newMasterLabel: String = "New master password (min 8)"
            override val masterChangedToast: String = "Master password updated!"
            override val aliasSectionTitle: String = "Email Aliases (SimpleLogin / Addy.io)"
            override val aliasProviderLabel: String = "Alias provider"
            override val aliasKeyLabel: String = "API key"
            override val aliasGenBtn: String = "Generate alias"
            override val aliasCreatedToast: String = "Email alias created & copied!"
            override val customFieldsTitle: String = "Custom Fields"
            override val addCustomFieldBtn: String = "+ Add field"
            override val customFieldNameHint: String = "Label (PIN, UID...)"
            override val customFieldValueHint: String = "Value"
            override val tagsFieldLabel: String = "Tags (comma-separated)"
            override val autoBackupTitle: String = "Automatic Local Backup (.skdb)"
            override val autoBackupDesc: String = "Silently saves an encrypted sovkey-auto-backup.skdb copy to your chosen folder on every change."
            override val autoBackupPickBtn: String = "Choose folder"
            override val autoBackupNowBtn: String = "Backup now"
            override val autoBackupDisableBtn: String = "Disable"
            override val autoBackupSavedToast: String = "Local backup updated!"
            override val autoBackupOffStatus: String = "Not configured"
            override val importBtn: String = "Import (Google Auth / CSV / JSON)"
            override val importTitle: String = "Import Data"
            override val importDesc: String = "Scan Google Authenticator export QR (otpauth-migration://) or import CSV / Bitwarden JSON files."
            override val importScanGauthBtn: String = "Scan Google Auth QR"
            override val importFileBtn: String = "Choose CSV / JSON File"
            override val importPasteHint: String = "Paste otpauth-migration:// or otpauth:// URI"
            override val importRunBtn: String = "Import"
            override val swipeFavAdded: String = "Added to favorites"
            override val swipeFavRemoved: String = "Removed from favorites"
            override val allowScreenshotsLabel: String = "Allow screenshots"
            override val allowScreenshotsDesc: String = "Off by default (FLAG_SECURE blocks screenshots and hides screen previews in Recents). Enable only when needed."
            override val smartQrTitle: String = "Smart QR Scanner"
            override val smartQrHint: String = "Point at a SovKey PC Sync QR, a 2FA code (otpauth://), or a Google Authenticator migration QR."
            override val smartQrFound2fa: String = "2FA Code (TOTP) Detected"
            override val smartQrUnrecognized: String = "Unrecognized QR format. Supports SovKey Sync, 2FA, and Google Auth."
            override val smartQrRescan: String = "Scan again"
            override val smartQrAttachedToast: String = "2FA code attached!"
            override val duplicateBtn: String = "Duplicate"
            override val copySuffix: String = "(copy)"
            override val duplicatedToast: String = "Entry duplicated"
            override val clipboardClearLabel: String = "Clipboard auto-clear"
            override val urlMatchModeLabel: String = "URL match mode"
            override val urlMatchBase: String = "Base domain (default)"
            override val urlMatchHost: String = "Exact host (subdomain)"
            override val urlMatchExact: String = "Exact URL"
            override val urlMatchNever: String = "Never auto-fill"
            override val emptyTrashBtn: String = "Empty Trash"
            override val emptyTrashConfirm: String = "Permanently delete all items in Trash?"
            override val trashEmptiedToast: String = "Trash emptied"
            override val backupReminderTitle: String = "Time to back up your vault"
            override val backupReminderDesc: String = "No recent backup or cloud sync detected. Export an encrypted .skdb file to stay safe."
            override val backupReminderAction: String = "Export backup"
            override val plainExportBtn: String = "Export CSV / JSON (unencrypted)"
            override val plainExportTitle: String = "Unencrypted Export"
            override val plainExportWarn: String = "Warning: CSV and JSON files are NOT encrypted! Confirm your master password to export and delete the file after migration."
            override val exportCsvBtn: String = "Save CSV"
            override val exportJsonBtn: String = "Save JSON"
            override val exportedToast: String = "Export completed!"
            override val emergencySheetBtn: String = "Emergency Recovery Sheet (PDF / Print)"
            override val emergencySheetDesc: String = "Printable blank form to write down your master password by hand (no secrets included in PDF)."
            override val sortRecent: String = "Recent"
            override val sortName: String = "A–Z"
            override val sortUpdated: String = "Updated"
            override val compactCardsLabel: String = "Compact list cards"
            override val favoritesStripLabel: String = "Favorites strip under search"
            override val ctxCopyLogin: String = "Copy login"
            override val ctxCopyPass: String = "Copy password"
            override val ctxCopy2fa: String = "Copy 2FA"
            override val ctxMoveTrash: String = "Move to Trash"
            override val show2faQrBtn: String = "Show 2FA QR code"
            override val show2faQrTitle: String = "2FA QR Code (TOTP)"
            override val show2faQrWarn: String = "Keep this QR private — anyone who scans it can generate your 2FA codes."
            override val confirmIdentityTitle: String = "Confirm identity"
            override val syncPresetGithub: String = "GitHub Gist (Free & Recommended)"
            override val syncPresetCustom: String = "Custom WebDAV URL"
            override val syncGistIdLabel: String = "Gist ID (optional — auto-created)"
            override val syncGistTokenLabel: String = "GitHub Token (gist scope only)"
            override val syncGistCreateTokenBtn: String = "Create GitHub token (gist) ↗"
            override val syncGistHint: String = "100% free & encrypted (AES-256-GCM). Create a classic token with ONLY the 'gist' checkbox and paste it below."
            override val quickQrLabel: String = "QR Scan"
            override val quickGenLabel: String = "Generator"
            override val quickHealthLabel: String = "Audit"
            override val quickSyncLabel: String = "Sync"
            override val syncSection: String = "Cloud Sync"
            override val syncPresetLabel: String = "Cloud service"
            override val syncOff: String = "Off"
            override val syncUrlLabel: String = "WebDAV File URL"
            override val syncUserLabel: String = "Username / Email"
            override val syncPassLabel: String = "App Password"
            override val syncAutoLabel: String = "Auto-sync on unlock & edits"
            override val syncSaveBtn: String = "Save"
            override val syncNowBtn: String = "Sync Now"
            override val syncNever: String = "Not synced yet"
            override val syncRunning: String = "Syncing..."
            override val syncNeedPass: String = "Enter remote vault master password (needed once):"
            override val syncDone: String = "Synced!"
            override val p2pSection: String = "Direct PC Sync (No Cloud)"
            override val p2pDesc: String = "Scan QR codes from SovKey desktop extension (Settings → Sync → Send via QR) or send back to PC."
            override val p2pSendBtn: String = "Send via QR"
            override val p2pRecvBtn: String = "Receive QR / Code"
            override val p2pSendTitle: String = "Send Vault to PC"
            override val p2pRecvTitle: String = "Receive & Merge Vault"
            override val p2pCopyCode: String = "Copy VK1 Code"
            override val p2pScanCamera: String = "Scan QR with Camera"
            override val p2pPasteHint: String = "Or paste VK1:... code here"
            override val p2pRemotePassHint: String = "Incoming master password (if different salt)"
            override val p2pMergeBtn: String = "Merge into Vault"
            override val p2pPasteClipboardBtn: String = "Paste from Clipboard (fast)"
            override val p2pMissingPrefix: String = "Missing:"
            override val p2pReadyToMerge: String = "All parts received! Tap Merge below."
            override val dataSection: String = "Backup & Trash"
            override val exportBackupBtn: String = "Export Backup (.skdb)"
            override val smartMergeFileBtn: String = "Smart Merge File"
            override val trashBtn: String = "Trash (30 days)"
            override val trashEmpty: String = "Trash is empty"
            override val restoreBtn: String = "Restore"
            override val deleteForeverBtn: String = "Delete"
            override val wipeVaultBtn: String = "Reset Vault"
            override val wipeConfirm: String = "Permanently delete ALL local SovKey data from this phone?"
            override val secSuffix: String = "s"
            override val langPickerTitle: String = "Select Language"
            override val langSearchHint: String = "Search language..."
            override val setupGistBtn: String = "Sign in via GitHub Gist"
            override val setupGistTitle: String = "Sign in via GitHub Gist"
            override val setupGistScanBtn: String = "Scan Pairing QR"
            override val setupGistTokenHint: String = "GitHub token (ghp_...) or SKGH:... code"
            override val setupGistConnectBtn: String = "Download & Unlock"
            override val pairDeviceBtn: String = "Pair 2nd Device (QR / Code)"
            override val pairDeviceTitle: String = "Pair 2nd Device (GitHub Gist)"
            override val pairDeviceHint: String = "Scan this QR or copy the code on your second device. Contains only your gist token (no master password)."
            override val pairCopyCodeBtn: String = "Copy Pairing Code"
            override val pairCodeCopiedToast: String = "Pairing code copied!"
            override val pairCodeAppliedToast: String = "Pairing code applied!"
            override val saltAlignedToast: String = "Sync keys unified — no more password prompts!"
            override val saltAlignedBioToast: String = "Sync keys unified! Re-enable fingerprint in Security."
            override val kdfLabel: String = "Encryption (KDF)"
            override val kdfUpgradeBtn: String = "Upgrade to Argon2id (v2)"
            override val kdfUpgradeTitle: String = "Upgrade Encryption (Argon2id v2)"
            override val kdfUpgradeDesc: String = "Re-encrypts your vault with Argon2id (64 MB, 3 iterations) for stronger resistance against GPU cracking."
            override val kdfUpgradedToast: String = "Vault upgraded to Argon2id (v2)!"
            override val kdfUpgradedBioToast: String = "Upgraded to Argon2id (v2)! Please re-enable fingerprint."
            override val tabCards: String = "Cards"
            override val typeCard: String = "Bank Card"
            override val otpTypeLabel: String = "2FA type"
            override val hotpCounterLabel: String = "Counter"
            override val hotpNextBtn: String = "Next ↻"
            override val hotpAdvancedToast: String = "HOTP counter advanced"
            override val cardHolderLabel: String = "Cardholder name"
            override val cardNumberLabel: String = "Card number"
            override val cardExpiryLabel: String = "Expiry"
            override val cardExpMonthLabel: String = "Month (MM)"
            override val cardExpYearLabel: String = "Year (YY)"
            override val cardCvvLabel: String = "CVV / CVC"
            override val cardPinLabel: String = "PIN (optional)"
            override val cardValidLuhn: String = "Valid card number (Luhn ✓)"
            override val cardInvalidLuhn: String = "Check card number"
            override val attachmentsTitle: String = "Encrypted Attachments (max 1 MB)"
            override val attachFileBtn: String = "Attach file"
            override val attachmentSingleLabel: String = "File"
            override val downloadAttachmentBtn: String = "Save file"
            override val storageCardTitle: String = "Encrypted Attachments Storage"
            override val attachmentAddedToast: String = "File attached"
            override val attachmentSavedToast: String = "File decrypted and saved"
            override val attachmentTooLargeToast: String = "File exceeds 1 MB limit"
            override val attachmentQuotaExceededToast: String = "Vault attachment limit (5 MB) exceeded"
            override val tabIdentity: String = "Identity"
            override val typeIdentity: String = "Identity"
            override val idFullNameLabel: String = "Full name"
            override val idEmailLabel: String = "Email"
            override val idPhoneLabel: String = "Phone"
            override val idCompanyLabel: String = "Company / Organization"
            override val idAddressLabel: String = "Street address"
            override val idCityLabel: String = "City"
            override val idPostalLabel: String = "Postal code"
            override val idCountryLabel: String = "Country"
            override val idNumberLabel: String = "ID / Passport number"
            override val verifyBackupBtn: String = "Verify Backup"
            override val verifyBackupTitle: String = "Read-Only Backup Verification"
            override val verifyBackupDesc: String = "Tests decryption of a .skdb / .vkdb file in memory without modifying your current vault."
            override val verifyBackupRunBtn: String = "Check Backup"
            override val verifyBackupValid: String = "Backup valid"
            override val verifyBackupBadPass: String = "Wrong master password for this backup file"
            override val verifyBackupInvalidFile: String = "File is not a valid SovKey (.skdb / .vkdb) backup"
            override val quickCopyTitle: String = "Quick Copy"
            override val tileSubUnlocked: String = "2FA / Passwords"
            override val tileSubLocked: String = "Open"
            override val afChooseEntry: String = "Choose entry..."
            override val afOtherEntries: String = "Other entries..."
            override val pkSaveDesc: String = "Save Passkey in SovKey"
            override val smartQrGithubConfirmTitle: String = "Connect GitHub Gist Sync?"
            override val smartQrGithubConfirmWarn: String = "Warning: your current cloud sync settings will be replaced and your vault will sync with this GitHub Gist. Only confirm if you generated this QR code yourself."
            override val smartQrGithubNewGist: String = "New secret Gist (will be created automatically)"
            override val smartQrGithubConfirmBtn: String = "Confirm & Sync"
        }

        private fun matchLocaleCode(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val norm = raw.trim().replace('-', '_')
            val lower = norm.lowercase(Locale.ROOT)

            SUPPORTED_CODE_MAP[lower]?.let { return it.code }

            if (lower.startsWith("zh")) {
                return if (lower.contains("tw") || lower.contains("hk") || lower.contains("mo") || lower.contains("hant")) {
                    "zh_TW"
                } else {
                    "zh_CN"
                }
            }
            if (lower.startsWith("pt")) {
                return if (lower.contains("pt_pt")) "pt_PT" else "pt_BR"
            }
            if (lower == "be" || lower.startsWith("be_")) {
                return "ru"
            }

            val base = lower.substringBefore('_')
            SUPPORTED_CODE_MAP[base]?.let { return it.code }
            return null
        }

        fun detectSystemCode(): String {
            val loc = Locale.getDefault()
            val tag = loc.toLanguageTag()
            return matchLocaleCode(tag)
                ?: matchLocaleCode("${loc.language}_${loc.country}")
                ?: matchLocaleCode(loc.language)
                ?: "en"
        }

        fun resolveCode(pref: String): String {
            val trimmed = pref.trim()
            if (trimmed.isEmpty() || trimmed.equals("auto", ignoreCase = true)) {
                return detectSystemCode()
            }
            return matchLocaleCode(trimmed) ?: detectSystemCode()
        }

        fun isRtl(pref: String): Boolean = resolveCode(pref) in RTL_CODES

        fun nativeNameFor(code: String): String =
            SUPPORTED_LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }?.nativeName ?: "English"

        fun displayLabel(pref: String, autoLabel: String): String {
            val trimmed = pref.trim()
            if (trimmed.isEmpty() || trimmed.equals("auto", ignoreCase = true)) {
                val detected = detectSystemCode()
                return "$autoLabel (${nativeNameFor(detected)})"
            }
            return nativeNameFor(resolveCode(trimmed))
        }

        private fun loadFromAssets(code: String): AppStrings? {
            val ctx = appContext ?: return null
            return try {
                val rawJson = ctx.assets.open("i18n/$code.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val obj = JSONObject(rawJson)
                val map = HashMap<String, String>(obj.length() + 16)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k, "")
                    if (v.isNotEmpty()) map[k] = v
                }
                JsonAppStrings(map, EN)
            } catch (_: Exception) {
                null
            }
        }

        fun resolve(pref: String): AppStrings {
            val code = resolveCode(pref)
            if (code == "ru") return RU
            if (code == "en") return EN
            cache[code]?.let { return it }
            val loaded = loadFromAssets(code) ?: return EN
            cache[code] = loaded
            return loaded
        }
    }
}
