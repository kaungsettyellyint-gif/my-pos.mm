package com.example.i18n

import androidx.compose.runtime.compositionLocalOf
import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppLanguage(val code: String, val label: String) {
    MY("my", "မြန်မာ"),
    EN("en", "English")
}

data class PosStrings(
    val language: AppLanguage,
    val appName: String,
    val tagline: String,
    val signInWithGoogle: String,
    val signingIn: String,
    val signOut: String,
    val ownerRole: String,
    val employeeRole: String,
    val navDashboard: String,
    val navPos: String,
    val navProducts: String,
    val navInventory: String,
    val navHistory: String,
    val navSettings: String,

    // Preview Demo Mode (Debug Only)
    val previewModeBanner: String,
    val exitPreviewSession: String,
    val enterPreviewDemo: String,
    val previewModeHint: String,

    // Business Setup
    val setupTitle: String,
    val setupSubtitle: String,
    val createBusinessTab: String,
    val joinBusinessTab: String,
    val businessName: String,
    val businessType: String,
    val businessAddress: String,
    val phoneNumber: String,
    val mainBranchName: String,
    val ownerName: String,
    val preloadDemoData: String,
    val preloadDemoDesc: String,
    val createBusinessBtn: String,
    val quickDemoBtn: String,
    val joinBusinessIdLabel: String,
    val joinBusinessHint: String,
    val joinBusinessBtn: String,

    // Dashboard
    val todaySales: String,
    val totalTransactions: String,
    val productsInStock: String,
    val lowStockProducts: String,
    val outOfStockProducts: String,
    val dailySalesSummary: String,
    val last7Days: String,
    val quickActions: String,
    val openPos: String,
    val scanBarcode: String,
    val addProduct: String,
    val stockAlerts: String,
    val allStockHealthy: String,
    val demoWalkthroughTitle: String,
    val demoWalkthroughDesc: String,
    val startDemoCheckout: String,

    // Products
    val productsTitle: String,
    val searchProductsHint: String,
    val allCategories: String,
    val editProduct: String,
    val deleteProduct: String,
    val archiveProduct: String,
    val restoreProduct: String,
    val showArchivedFilter: String,
    val productDetailTitle: String,
    val unitLabel: String,
    val variantsLabel: String,
    val variantsHint: String,
    val profitMarginLabel: String,
    val productName: String,
    val skuLabel: String,
    val barcodeLabel: String,
    val categoryLabel: String,
    val purchasePriceMmk: String,
    val sellingPriceMmk: String,
    val stockQuantityLabel: String,
    val minStockAlertLabel: String,
    val pickProductPhoto: String,
    val saveProduct: String,
    val cancel: String,
    val confirm: String,
    val deleteConfirmMsg: String,
    val ownerOnlyNotice: String,
    val noProductsFound: String,
    val productFoundTitle: String,
    val addToCart: String,

    // Scanner
    val scannerTitle: String,
    val scannerSubtitle: String,
    val cameraPermissionTitle: String,
    val cameraPermissionDesc: String,
    val grantCameraPermission: String,
    val cameraUnavailableMsg: String,
    val manualBarcodeLabel: String,
    val manualBarcodeHint: String,
    val lookupBarcodeBtn: String,
    val quickTestCokeScan: String,
    val continuousScanActive: String,
    val barcodeNotFoundPrompt: String,
    val addNewWithBarcode: String,
    val scannedAddedToCart: String,

    // POS Checkout
    val posTitle: String,
    val cartTitle: String,
    val emptyCartTitle: String,
    val emptyCartDesc: String,
    val subtotal: String,
    val discount: String,
    val taxLabel: String,
    val serviceChargeLabel: String,
    val total: String,
    val checkoutBtn: String,
    val paymentTitle: String,
    val cashPayment: String,
    val bankQrPayment: String,
    val splitPayment: String,
    val splitCashPartLabel: String,
    val splitBankQrPartLabel: String,
    val splitInvalidMsg: String,
    val cashReceived: String,
    val changeDue: String,
    val exactAmount: String,
    val paymentRefLabel: String,
    val paymentRefHint: String,
    val completeSaleBtn: String,
    val processingSale: String,
    val insufficientStockMsg: String,
    val insufficientCashMsg: String,
    val saleCompletedTitle: String,
    val receiptNumberLabel: String,
    val sharePdf: String,
    val shareImage: String,
    val done: String,

    // Inventory
    val inventoryTitle: String,
    val stockListTab: String,
    val movementsTab: String,
    val allFilter: String,
    val lowStockFilter: String,
    val outOfStockFilter: String,
    val inStockBadge: String,
    val lowStockBadge: String,
    val outOfStockBadge: String,
    val restockBtn: String,
    val adjustBtn: String,
    val restockDialogTitle: String,
    val addQuantityLabel: String,
    val adjustDialogTitle: String,
    val newStockQtyLabel: String,
    val noteOptionalLabel: String,
    val movementInitial: String,
    val movementSale: String,
    val movementRestock: String,
    val movementAdjustment: String,
    val movementRefund: String,
    val noMovementsYet: String,

    // Sales History & Partial Refunds
    val salesHistoryTitle: String,
    val statusCompleted: String,
    val statusPartiallyRefunded: String,
    val statusRefunded: String,
    val processRefund: String,
    val refundConfirmTitle: String,
    val refundConfirmDesc: String,
    val refundReasonLabel: String,
    val refundQtyRemaining: String,
    val refundSelectItemsHint: String,
    val noSalesYet: String,
    val itemsUnit: String,
    val cashierLabel: String,

    // Settings
    val settingsTitle: String,
    val businessProfileSection: String,
    val taxRatePercentLabel: String,
    val serviceChargePercentLabel: String,
    val branchesSection: String,
    val addBranch: String,
    val branchName: String,
    val mainBranchTag: String,
    val staffSection: String,
    val inviteEmployee: String,
    val employeeEmailLabel: String,
    val shareBusinessIdNote: String,
    val preferencesSection: String,
    val languageLabel: String,
    val darkModeLabel: String,
    val saveChanges: String,
    val savedSuccess: String,

    // Advanced Cash & Myanmar MM QR Payment Module
    val cashPaymentCardTitle: String,
    val cashPaymentCardSubtitle: String,
    val mmQrPaymentCardTitle: String,
    val mmQrPaymentCardSubtitle: String,
    val mmQrNotConfiguredMsg: String,
    val cashConfirmStepTitle: String,
    val cashConfirmBtn: String,
    val cashReviewStepBtn: String,
    val mmQrHeaderSubtitle: String,
    val mmQrScanInstruction: String,
    val mmQrEnlargeBtn: String,
    val mmQrReturnCheckoutBtn: String,
    val mmQrConfirmReceivedBtn: String,
    val mmQrConfirmDialogTitle: String,
    val mmQrConfirmDialogMessage: String,
    val mmQrConfirmSuccessMsg: String,
    val mmQrOwnerOnlyConfirmNote: String,
    val mmQrStaticManualNote: String,
    val mmQrPendingBadge: String,
    val mmQrOfflineQueuedBadge: String,
    val mmQrOfflineQueuedMsg: String,
    val mmQrSettingsTitle: String,
    val mmQrSettingsSubtitle: String,
    val mmQrConfiguredBadge: String,
    val mmQrNotSetBadge: String,
    val mmQrUploadGalleryBtn: String,
    val mmQrCaptureCameraBtn: String,
    val mmQrReplaceBtn: String,
    val mmQrRemoveBtn: String,
    val mmQrRemoveConfirmMsg: String,
    val mmQrBranchScopeLabel: String,
    val mmQrDefaultBranchScope: String,
    val mmQrUploadSuccessMsg: String,
    val mmQrRemovedSuccessMsg: String,
    val mmQrUploadingMsg: String,
    val pendingMmQrTitle: String,
    val pendingMmQrEmpty: String,
    val pendingMmQrCancelBtn: String,
    val pendingMmQrCancelSuccessMsg: String,
    val pendingMmQrOpenQrBtn: String,
    val pendingMmQrSyncOfflineBtn: String,
    val pendingMmQrSyncedMsg: String,
    val pendingDurationLabel: String,
    val statusPendingConfirmation: String,
    val statusCancelled: String,
    val statusExpired: String,
    val dailyCashSalesLabel: String,
    val dailyMmQrSalesLabel: String,
    val dailyCompletedSalesLabel: String,
    val dailyPendingMmQrLabel: String,
    val dailyCancelledLabel: String,
    val dailyRefundsLabel: String
) {
    val statusLocalConfirmationPendingSync: String
        get() = "အတည်ပြုပြီး — Sync စောင့်ဆိုင်းနေသည်"

    val statusSyncFailed: String
        get() = if (language == AppLanguage.MY) "Sync မအောင်မြင်ပါ" else "Sync Failed"

    val mmQrOfflineConfirmDialogTitle: String
        get() = if (language == AppLanguage.MY) {
            "အော့ဖ်လိုင်း အတည်ပြုချက် သိမ်းဆည်းမည်"
        } else {
            "Save Offline Confirmation"
        }

    val mmQrOfflineConfirmDialogMessage: String
        get() = if (language == AppLanguage.MY) {
            "လက်ရှိတွင် အင်တာနက်ချိတ်ဆက်မှု မရှိပါ။ ဤအတည်ပြုချက်ကို စက်တွင်း၌ လုံခြုံစွာ သိမ်းဆည်းထားပြီး အင်တာနက်ပြန်ရချိန်တွင် ဆာဗာသို့ အလိုအလျောက် Sync လုပ်၍ အရောင်းနှင့် စတော့ကို အတည်ပြုပေးပါမည်။"
        } else {
            "No internet connection is currently available. This confirmation will be saved locally on your device and synchronized automatically with the server once internet returns."
        }

    val mmQrOfflineConfirmSaveBtn: String
        get() = if (language == AppLanguage.MY) {
            "စက်တွင်းသိမ်းပြီး Sync စောင့်မည်"
        } else {
            "Save Locally & Sync Later"
        }

    val mmQrOfflineSavedBanner: String
        get() = "ငွေပေးချေမှု အတည်ပြုချက်ကို သိမ်းဆည်းပြီးပါပြီ။ Internet ပြန်ရပါက အလိုအလျောက် Sync လုပ်ပါမည်။"

    val mmQrFirebaseOfflineDialogMessage: String
        get() = if (language == AppLanguage.MY) {
            "အင်တာနက်ချိတ်ဆက်ထားသော်လည်း Firebase ဆာဗာသို့ ယာယီချိတ်ဆက်မရပါ။ ဤအတည်ပြုချက်ကို စက်တွင်း၌ သိမ်းဆည်းထားပြီး ဆာဗာပြန်လည်ချိတ်ဆက်မိချိန်တွင် အလိုအလျောက် Sync လုပ်ပေးပါမည်။"
        } else {
            "Internet is available, but Firebase is temporarily unreachable. You can save this confirmation locally and it will sync automatically once Firebase reconnects."
        }

    val firebaseDisconnectedBanner: String
        get() = if (language == AppLanguage.MY) {
            "အင်တာနက်ရှိသော်လည်း Firebase ဆာဗာနှင့် ချိတ်ဆက်မရပါ"
        } else {
            "Internet is available, but Firebase server is disconnected"
        }

    val firebaseReconnectBtn: String
        get() = if (language == AppLanguage.MY) "ပြန်ချိတ်ဆက်မည်" else "Reconnect"

    val internetUnavailableBanner: String
        get() = if (language == AppLanguage.MY) {
            "အင်တာနက်ချိတ်ဆက်မှု မရှိပါ — အတည်ပြုချက်များကို စက်တွင်း၌ သိမ်းဆည်းပြီး အလိုအလျောက် Sync လုပ်ပါမည်"
        } else {
            "No internet connection — confirmations will be saved locally and synced automatically"
        }

    val waitingForSyncSectionTitle: String
        get() = if (language == AppLanguage.MY) "Sync စောင့်ဆိုင်းနေသည်" else "Waiting for Sync"

    val waitingForSyncDisclaimer: String
        get() = if (language == AppLanguage.MY) {
            "ဆာဗာမှ အတည်မပြုမချင်း တရားဝင်နေ့စဉ်ရောင်းအားနှင့် စတော့တွင် မထည့်သွင်းသေးပါ"
        } else {
            "Excluded from official daily sales and inventory totals until server confirms"
        }

    val syncingInProgressLabel: String
        get() = if (language == AppLanguage.MY) "ဆာဗာနှင့် Sync လုပ်နေသည်..." else "Syncing with server..."

    val retrySyncBtn: String
        get() = if (language == AppLanguage.MY) "ပြန်လည် Sync လုပ်မည်" else "Retry Sync"

    val syncSuccessBanner: String
        get() = if (language == AppLanguage.MY) {
            "ဆာဗာနှင့် Sync အောင်မြင်ပြီး အရောင်းအတည်ပြုပြီးပါပြီ"
        } else {
            "Server confirmed & completed synced MM QR sale(s)"
        }

    val syncFailedBanner: String
        get() = if (language == AppLanguage.MY) {
            "Sync မအောင်မြင်ပါ — အလိုအလျောက် ပြန်စမ်းမည် သို့မဟုတ် ပြန်လည် Sync လုပ်ပါ"
        } else {
            "Sync failed — retry scheduled or tap Retry Sync"
        }

    val offlineStatusBadge: String
        get() = if (language == AppLanguage.MY) "အော့ဖ်လိုင်း" else "Offline"

    val appUpdateAvailableTitle: String
        get() = if (language == AppLanguage.MY) {
            "My POS ဗားရှင်းအသစ် ရရှိနိုင်ပါပြီ"
        } else {
            "New My POS Update Available"
        }

    val appUpdateAvailableBody: String
        get() = if (language == AppLanguage.MY) {
            "လုပ်ဆောင်ချက်အသစ်များနှင့် တည်ငြိမ်မှုတိုးတက်မှုများအတွက် Google Play မှတဆင့် အပ်ဒိတ်လုပ်ပါ။"
        } else {
            "Update via Google Play to get the latest POS improvements and stability fixes."
        }

    val appUpdateNowBtn: String
        get() = if (language == AppLanguage.MY) "ယခု အပ်ဒိတ်လုပ်မည်" else "Update Now"

    val appUpdateLaterBtn: String
        get() = if (language == AppLanguage.MY) "နောက်မှ" else "Later"

    val appUpdateDownloading: String
        get() = if (language == AppLanguage.MY) "အပ်ဒိတ် ဒေါင်းလုဒ်လုပ်နေသည်..." else "Downloading update..."

    val appUpdateReadyTitle: String
        get() = if (language == AppLanguage.MY) {
            "အပ်ဒိတ် အသင့်ဖြစ်ပါပြီ — ထည့်သွင်းရန် ပြန်ဖွင့်ပါ"
        } else {
            "Update downloaded — restart to install"
        }

    val appUpdateRestartBtn: String
        get() = if (language == AppLanguage.MY) "ပြန်ဖွင့်ပြီး ထည့်သွင်းမည်" else "Restart & Install"

    val appUpdateCheckSection: String
        get() = if (language == AppLanguage.MY) "အက်ပ် ဗားရှင်းနှင့် အပ်ဒိတ်" else "App Version & Updates"

    val appUpdateCheckBtn: String
        get() = if (language == AppLanguage.MY) "အပ်ဒိတ် စစ်ဆေးမည်" else "Check for Updates"

    val appUpdateUpToDateMsg: String
        get() = if (language == AppLanguage.MY) {
            "နောက်ဆုံးဗားရှင်းကို အသုံးပြုနေပါသည်"
        } else {
            "You are on the latest version"
        }
}

val MyanmarPosStrings = PosStrings(
    language = AppLanguage.MY,
    appName = "My POS",
    tagline = "မြန်မာလက်လီဆိုင်များအတွက် စနစ်ကျသော အရောင်းနှင့် စတော့စီမံခန့်ခွဲမှု",
    signInWithGoogle = "Google အကောင့်ဖြင့် ဝင်ရောက်မည်",
    signingIn = "ဝင်ရောက်နေပါသည်...",
    signOut = "အကောင့်မှ ထွက်မည်",
    ownerRole = "ဆိုင်ပိုင်ရှင်",
    employeeRole = "ဝန်ထမ်း / ကောင်တာ",
    navDashboard = "ပင်မ",
    navPos = "အရောင်း",
    navProducts = "ကုန်ပစ္စည်း",
    navInventory = "စတော့",
    navHistory = "မှတ်တမ်း",
    navSettings = "ဆက်တင်",

    previewModeBanner = "PREVIEW DEMO",
    exitPreviewSession = "Preview မှ ထွက်မည်",
    enterPreviewDemo = "Preview Demo ဖြင့် စမ်းသပ်မည်",
    previewModeHint = "Debug Preview စမ်းသပ်စနစ် • ဒေတာများကို စက်တွင်း၌ သိမ်းဆည်းထားသည်",

    setupTitle = "ဆိုင်လုပ်ငန်း စတင်တည်ဆောက်မည်",
    setupSubtitle = "ဆိုင်အသစ်ဖွင့်လှစ်ပါ သို့မဟုတ် ရှိပြီးသားဆိုင်တွင် ဝန်ထမ်းအဖြစ် ချိတ်ဆက်ပါ",
    createBusinessTab = "ဆိုင်အသစ်ဖွင့်မည်",
    joinBusinessTab = "ဝန်ထမ်းအဖြစ် ဝင်မည်",
    businessName = "ဆိုင်အမည်",
    businessType = "လုပ်ငန်းအမျိုးအစား",
    businessAddress = "ဆိုင်လိပ်စာ",
    phoneNumber = "ဖုန်းနံပါတ်",
    mainBranchName = "ပင်မဆိုင်ခွဲအမည်",
    ownerName = "ပိုင်ရှင်အမည်",
    preloadDemoData = "စမ်းသပ်ကုန်ပစ္စည်းများ ထည့်သွင်းမည်",
    preloadDemoDesc = "Coca-Cola (၅), သောက်ရေသန့် (၁၀), ခေါက်ဆွဲခြောက် (၂၀)",
    createBusinessBtn = "လုပ်ငန်း စတင်မည်",
    quickDemoBtn = "Demo Mart ဖြင့် အမြန်စမ်းသပ်မည်",
    joinBusinessIdLabel = "လုပ်ငန်း ID (Business ID)",
    joinBusinessHint = "ဆိုင်ပိုင်ရှင်ထံမှ ရရှိသော Business ID ထည့်ပါ",
    joinBusinessBtn = "ဆိုင်နှင့် ချိတ်ဆက်မည်",

    todaySales = "ယနေ့ရောင်းအား",
    totalTransactions = "အရောင်းအကြိမ်ရေ",
    productsInStock = "လက်ကျန်ပစ္စည်း",
    lowStockProducts = "လက်ကျန်နည်း",
    outOfStockProducts = "ကုန်နေသောပစ္စည်း",
    dailySalesSummary = "နေ့စဉ်အရောင်းအကျဉ်းချုပ်",
    last7Days = "နောက်ဆုံး ၇ ရက်",
    quickActions = "အမြန်လုပ်ဆောင်ချက်များ",
    openPos = "အရောင်းကောင်တာ",
    scanBarcode = "ဘားကုဒ်စကန်",
    addProduct = "ပစ္စည်းအသစ်ထည့်",
    stockAlerts = "စတော့သတိပေးချက်များ",
    allStockHealthy = "ကုန်ပစ္စည်းလက်ကျန်အားလုံး ကောင်းမွန်ပါသည်",
    demoWalkthroughTitle = "စတော့အလိုအလျောက်နုတ်ယူမှု စမ်းသပ်ရန်",
    demoWalkthroughDesc = "Coca-Cola (လက်ကျန် ၅) ကို ၁ ခုရောင်းချပြီး လက်ကျန် ၄ ဖြစ်သွားကြောင်း စစ်ဆေးပါ",
    startDemoCheckout = "POS ဖွင့်၍ စမ်းသပ်မည်",

    productsTitle = "ကုန်ပစ္စည်းစီမံခန့်ခွဲမှု",
    searchProductsHint = "အမည်၊ SKU သို့မဟုတ် ဘားကုဒ်ဖြင့် ရှာပါ...",
    allCategories = "အားလုံး",
    editProduct = "ပြင်ဆင်မည်",
    deleteProduct = "ဖျက်မည်",
    archiveProduct = "သိမ်းထားမည်",
    restoreProduct = "ပြန်ဖွင့်မည်",
    showArchivedFilter = "သိမ်းထားသည်များ",
    productDetailTitle = "ကုန်ပစ္စည်း အသေးစိတ်",
    unitLabel = "ယူနစ် (Unit)",
    variantsLabel = "အမျိုးအစားခွဲများ (ကော်မာခံပါ)",
    variantsHint = "ဥပမာ - 330ml, 500ml",
    profitMarginLabel = "တစ်ခုချင်းအမြတ်",
    productName = "ကုန်ပစ္စည်းအမည်",
    skuLabel = "SKU ကုဒ်",
    barcodeLabel = "ဘားကုဒ်",
    categoryLabel = "အမျိုးအစား",
    purchasePriceMmk = "ဝယ်ဈေး (MMK)",
    sellingPriceMmk = "ရောင်းဈေး (MMK)",
    stockQuantityLabel = "လက်ရှိစတော့အရေအတွက်",
    minStockAlertLabel = "သတိပေးမည့် အနည်းဆုံးလက်ကျန်",
    pickProductPhoto = "ပစ္စည်းဓာတ်ပုံ ရွေးမည်",
    saveProduct = "သိမ်းဆည်းမည်",
    cancel = "မလုပ်တော့ပါ",
    confirm = "အတည်ပြုမည်",
    deleteConfirmMsg = "ဤကုန်ပစ္စည်းကို ဖျက်ရန် သေချာပါသလား?",
    ownerOnlyNotice = "ဆိုင်ပိုင်ရှင်သာ ပြင်ဆင်/ဖျက်နိုင်ပါသည်",
    noProductsFound = "ကုန်ပစ္စည်း မတွေ့ပါ",
    productFoundTitle = "ကုန်ပစ္စည်း တွေ့ရှိပါသည်",
    addToCart = "ခြင်းထဲထည့်မည်",

    scannerTitle = "ဘားကုဒ် စကန်ဖတ်စက်",
    scannerSubtitle = "EAN-13, UPC, Code 128, QR ကုဒ်များကို ကင်မရာဖြင့် စကန်ဖတ်ပါ",
    cameraPermissionTitle = "ကင်မရာခွင့်ပြုချက် လိုအပ်ပါသည်",
    cameraPermissionDesc = "ကုန်ပစ္စည်းဘားကုဒ်များကို စကန်ဖတ်ရန် ဖုန်းကင်မရာခွင့်ပြုချက် ပေးပါ",
    grantCameraPermission = "ကင်မရာခွင့်ပြုမည်",
    cameraUnavailableMsg = "ဤစက်တွင် ကင်မရာဖွင့်မရပါ — အောက်တွင် ဘားကုဒ်ကိုယ်တိုင်ရိုက်ထည့်ပါ",
    manualBarcodeLabel = "ဘားကုဒ် ကိုယ်တိုင်ရိုက်ထည့်ရန်",
    manualBarcodeHint = "ဥပမာ - 5449000000996",
    lookupBarcodeBtn = "ရှာဖွေမည်",
    quickTestCokeScan = "Coca-Cola (5449000000996) စကန်စမ်းမည်",
    continuousScanActive = "ဆက်တိုက်စကန်ဖတ်မှု အသင့်ဖြစ်နေပါသည်",
    barcodeNotFoundPrompt = "ဤဘားကုဒ်အတွက် ကုန်ပစ္စည်းမရှိသေးပါ",
    addNewWithBarcode = "ဘားကုဒ်ဖြင့် ပစ္စည်းအသစ်ထည့်မည်",
    scannedAddedToCart = "ခြင်းထဲသို့ ထည့်သွင်းပြီးပါပြီ",

    posTitle = "အရောင်းကောင်တာ (POS)",
    cartTitle = "အရောင်းခြင်း",
    emptyCartTitle = "ခြင်းထဲတွင် ပစ္စည်းမရှိသေးပါ",
    emptyCartDesc = "ကုန်ပစ္စည်းကို နှိပ်ပါ သို့မဟုတ် ဘားကုဒ်စကန်ဖတ်ပါ",
    subtotal = "စုစုပေါင်း",
    discount = "လျှော့ဈေး (MMK)",
    taxLabel = "အခွန် (Tax)",
    serviceChargeLabel = "ဝန်ဆောင်ခ",
    total = "ကျသင့်ငွေ",
    checkoutBtn = "ငွေရှင်းမည်",
    paymentTitle = "ငွေပေးချေမှု အတည်ပြုမည်",
    cashPayment = "ငွေသား",
    bankQrPayment = "ဘဏ်/QR",
    splitPayment = "ခွဲရှင်း",
    splitCashPartLabel = "ငွေသားပမာဏ (MMK)",
    splitBankQrPartLabel = "ဘဏ်/QR ပမာဏ (MMK)",
    splitInvalidMsg = "ငွေသားနှင့် ဘဏ်/QR နှစ်ခုလုံး ၀ ထက်များပြီး စုစုပေါင်းကျသင့်ငွေ ပြည့်မီရမည်",
    cashReceived = "လက်ခံငွေ (MMK)",
    changeDue = "ပြန်အမ်းငွေ",
    exactAmount = "တိကျငွေ",
    paymentRefLabel = "ငွေလွှဲအမှတ်စဉ် / မှတ်ချက်",
    paymentRefHint = "KBZPay / WavePay / AYA Pay မှတ်ချက်",
    completeSaleBtn = "အရောင်းအတည်ပြုပြီး ဘောင်ချာထုတ်မည်",
    processingSale = "စတော့နှင့် အရောင်းကို သိမ်းဆည်းနေသည်...",
    insufficientStockMsg = "လက်ကျန်စတော့ မလုံလောက်ပါ",
    insufficientCashMsg = "လက်ခံငွေသည် ကျသင့်ငွေထက် နည်းနေပါသည်",
    saleCompletedTitle = "အရောင်းအောင်မြင်ပြီး စတော့နုတ်ယူပြီးပါပြီ",
    receiptNumberLabel = "ဘောင်ချာနံပါတ်",
    sharePdf = "PDF မျှဝေမည်",
    shareImage = "ပုံ (Image) မျှဝေမည်",
    done = "ပြီးပါပြီ",

    inventoryTitle = "စတော့နှင့် လှုပ်ရှားမှုမှတ်တမ်း",
    stockListTab = "လက်ရှိစတော့",
    movementsTab = "စတော့မှတ်တမ်း",
    allFilter = "အားလုံး",
    lowStockFilter = "လက်ကျန်နည်း",
    outOfStockFilter = "ကုန်နေ",
    inStockBadge = "လက်ကျန်ရှိ",
    lowStockBadge = "လက်ကျန်နည်း",
    outOfStockBadge = "ကုန်နေပြီ",
    restockBtn = "စတော့ဖြည့်",
    adjustBtn = "ညှိနှိုင်း",
    restockDialogTitle = "ကုန်ပစ္စည်း စတော့ဖြည့်မည်",
    addQuantityLabel = "ထပ်ဖြည့်မည့် အရေအတွက်",
    adjustDialogTitle = "စတော့အရေအတွက် ညှိနှိုင်းမည်",
    newStockQtyLabel = "စတော့အသစ် အရေအတွက်",
    noteOptionalLabel = "မှတ်ချက် (ရွေးချယ်ရန်)",
    movementInitial = "စတင်လက်ကျန်",
    movementSale = "အရောင်းနုတ်",
    movementRestock = "စတော့ဖြည့်",
    movementAdjustment = "စတော့ညှိ",
    movementRefund = "ပြန်အမ်းစတော့",
    noMovementsYet = "စတော့လှုပ်ရှားမှု မှတ်တမ်းမရှိသေးပါ",

    salesHistoryTitle = "အရောင်းမှတ်တမ်း",
    statusCompleted = "အောင်မြင်",
    statusPartiallyRefunded = "တစ်စိတ်တစ်ပိုင်း ပြန်အမ်း",
    statusRefunded = "ပြန်အမ်းပြီး",
    processRefund = "ငွေပြန်အမ်း / စတော့ပြန်ထည့်မည်",
    refundConfirmTitle = "ပြန်အမ်းမည့် ပစ္စည်းအရေအတွက် ရွေးပါ",
    refundConfirmDesc = "ပြန်အပ်သော ပစ္စည်းအရေအတွက်အတိုင်းသာ စတော့ထဲသို့ အလိုအလျောက် ပြန်ပေါင်းထည့်ပါမည်။",
    refundReasonLabel = "ပြန်အမ်းရသည့်အကြောင်းရင်း",
    refundQtyRemaining = "ပြန်အမ်းနိုင်",
    refundSelectItemsHint = "အနည်းဆုံး ၁ ခု ရွေးချယ်ပါ",
    noSalesYet = "အရောင်းမှတ်တမ်း မရှိသေးပါ",
    itemsUnit = "ခု",
    cashierLabel = "ကောင်တာ",

    settingsTitle = "လုပ်ငန်းနှင့် ဆက်တင်",
    businessProfileSection = "လုပ်ငန်းအချက်အလက်",
    taxRatePercentLabel = "အခွန်နှုန်း (%)",
    serviceChargePercentLabel = "ဝန်ဆောင်ခ (%)",
    branchesSection = "ဆိုင်ခွဲများ",
    addBranch = "ဆိုင်ခွဲအသစ်ထည့်မည်",
    branchName = "ဆိုင်ခွဲအမည်",
    mainBranchTag = "ပင်မဆိုင်ခွဲ",
    staffSection = "ဝန်ထမ်းနှင့် ဖိတ်ကြားချက်များ",
    inviteEmployee = "ဝန်ထမ်းဖိတ်ကြားမည်",
    employeeEmailLabel = "ဝန်ထမ်း Google အီးမေးလ်",
    shareBusinessIdNote = "ဝန်ထမ်းအား ဤ Business ID ပေးပို့၍ ချိတ်ဆက်ခိုင်းပါ",
    preferencesSection = "အက်ပ်ဆက်တင်များ",
    languageLabel = "ဘာသာစကား",
    darkModeLabel = "အမှောင်စနစ် (Dark Mode)",
    saveChanges = "ပြောင်းလဲမှု သိမ်းမည်",
    savedSuccess = "သိမ်းဆည်းပြီးပါပြီ",

    cashPaymentCardTitle = "ငွေသားပေးချေမှု (CASH)",
    cashPaymentCardSubtitle = "လက်ခံငွေထည့်သွင်း၍ ပြန်အမ်းငွေတွက်ချက်ပြီး ချက်ချင်းဘောင်ချာထုတ်မည်",
    mmQrPaymentCardTitle = "မြန်မာ MM QR ပေးချေမှု",
    mmQrPaymentCardSubtitle = "ဆိုင်၏ MM QR ကုဒ်ပြသ၍ ငွေဝင်ပြီးမှ ပိုင်ရှင်အတည်ပြုမည်",
    mmQrNotConfiguredMsg = "MM QR has not been configured by the business owner.",
    cashConfirmStepTitle = "ငွေသားပေးချေမှု နောက်ဆုံးအတည်ပြုချက်",
    cashConfirmBtn = "ငွေပေးချေပြီးကြောင်း အတည်ပြုမည်",
    cashReviewStepBtn = "အတည်ပြုစာမျက်နှာသို့ ဆက်သွားမည်",
    mmQrHeaderSubtitle = "Myanmar MM QR Payment",
    mmQrScanInstruction = "သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။",
    mmQrEnlargeBtn = "QR ချဲ့ကြည့်မည်",
    mmQrReturnCheckoutBtn = "POS သို့ ပြန်သွားမည်",
    mmQrConfirmReceivedBtn = "ငွေပေးချေပြီးကြောင်း အတည်ပြုမည်",
    mmQrConfirmDialogTitle = "MM QR ငွေလက်ခံရရှိမှု အတည်ပြုချက်",
    mmQrConfirmDialogMessage = "ဝယ်သူထံမှ ငွေပေးချေမှုကို အမှန်တကယ် လက်ခံရရှိပြီးပြီလား?",
    mmQrConfirmSuccessMsg = "MM QR ငွေပေးချေမှု အတည်ပြုပြီး စတော့နုတ်ယူပြီးပါပြီ",
    mmQrOwnerOnlyConfirmNote = "ဆိုင်ပိုင်ရှင် သို့မဟုတ် ခွင့်ပြုချက်ရ မန်နေဂျာသာ ငွေဝင်ကြောင်း အတည်ပြုနိုင်ပါသည်",
    mmQrStaticManualNote = "ဆိုင်ရှင်တင်ထားသော MM QR ပုံဖြစ်ပြီး ဘဏ်/မိုဘိုင်းငွေပေးချေမှုတွင် ငွေဝင်ကြောင်း ကိုယ်တိုင်စစ်ဆေးပြီးမှ အတည်ပြုပါ",
    mmQrPendingBadge = "အတည်ပြုရန် စောင့်ဆိုင်းနေသည်",
    mmQrOfflineQueuedBadge = "အော့ဖ်လိုင်း စောင့်ဆိုင်း",
    mmQrOfflineQueuedMsg = "အင်တာနက်မရှိသဖြင့် စောင့်ဆိုင်းစာရင်းတွင် သိမ်းထားပါသည် (အတည်မပြုရသေးပါ)",
    mmQrSettingsTitle = "MM QR ငွေပေးချေမှု ဆက်တင်",
    mmQrSettingsSubtitle = "ဆိုင်နှင့် ဆိုင်ခွဲအလိုက် MM QR ပုံတင်ခြင်း၊ ပြောင်းလဲခြင်းနှင့် ဖယ်ရှားခြင်း",
    mmQrConfiguredBadge = "MM QR အသင့်ရှိသည်",
    mmQrNotSetBadge = "MM QR မတင်ရသေးပါ",
    mmQrUploadGalleryBtn = "Gallery မှ QR ပုံရွေးမည်",
    mmQrCaptureCameraBtn = "ကင်မရာဖြင့် QR ရိုက်မည်",
    mmQrReplaceBtn = "QR ပုံအသစ်ပြောင်းမည်",
    mmQrRemoveBtn = "QR ပုံဖယ်ရှားမည်",
    mmQrRemoveConfirmMsg = "ဤဆိုင်ခွဲ၏ MM QR ပုံကို ဖယ်ရှားရန် သေချာပါသလား?",
    mmQrBranchScopeLabel = "MM QR သတ်မှတ်မည့် ဆိုင်ခွဲ",
    mmQrDefaultBranchScope = "ဆိုင်အားလုံးအတွက် ပင်မ MM QR",
    mmQrUploadSuccessMsg = "MM QR ပုံကို လုံခြုံစွာ သိမ်းဆည်းပြီးပါပြီ",
    mmQrRemovedSuccessMsg = "MM QR ပုံကို ဖယ်ရှားပြီးပါပြီ",
    mmQrUploadingMsg = "MM QR ပုံကို တင်နေပါသည်...",
    pendingMmQrTitle = "အတည်ပြုရန် စောင့်ဆိုင်း MM QR များ",
    pendingMmQrEmpty = "စောင့်ဆိုင်းနေသော MM QR ငွေပေးချေမှု မရှိပါ",
    pendingMmQrCancelBtn = "ပယ်ဖျက်မည်",
    pendingMmQrCancelSuccessMsg = "စောင့်ဆိုင်း MM QR ကို ပယ်ဖျက်ပြီးပါပြီ",
    pendingMmQrOpenQrBtn = "QR ပြန်ဖွင့်မည်",
    pendingMmQrSyncOfflineBtn = "အော့ဖ်လိုင်း စာရင်းချိတ်ဆက်မည်",
    pendingMmQrSyncedMsg = "အော့ဖ်လိုင်း MM QR စာရင်း ချိတ်ဆက်ပြီးပါပြီ",
    pendingDurationLabel = "စောင့်ဆိုင်းချိန်",
    statusPendingConfirmation = "အတည်ပြုရန် စောင့်ဆိုင်း",
    statusCancelled = "ပယ်ဖျက်ပြီး",
    statusExpired = "သက်တမ်းကုန်",
    dailyCashSalesLabel = "ငွေသားရောင်းအား",
    dailyMmQrSalesLabel = "MM QR ရောင်းအား",
    dailyCompletedSalesLabel = "အတည်ပြုပြီး စုစုပေါင်း",
    dailyPendingMmQrLabel = "စောင့်ဆိုင်း MM QR",
    dailyCancelledLabel = "ပယ်ဖျက်ပြီး",
    dailyRefundsLabel = "ပြန်အမ်းငွေ"
)

val EnglishPosStrings = PosStrings(
    language = AppLanguage.EN,
    appName = "My POS",
    tagline = "Modern Retail POS & Real-Time Inventory for Myanmar Shops",
    signInWithGoogle = "Sign in with Google",
    signingIn = "Signing in...",
    signOut = "Sign Out",
    ownerRole = "Owner",
    employeeRole = "Employee",
    navDashboard = "Home",
    navPos = "POS",
    navProducts = "Products",
    navInventory = "Stock",
    navHistory = "Sales",
    navSettings = "Settings",

    previewModeBanner = "PREVIEW DEMO",
    exitPreviewSession = "Exit Preview",
    enterPreviewDemo = "Continue in Preview Demo Mode",
    previewModeHint = "Debug Preview Session • Data persisted locally on device",

    setupTitle = "Set Up Your Shop",
    setupSubtitle = "Create your retail business or join an existing shop as an employee",
    createBusinessTab = "Create Business",
    joinBusinessTab = "Join as Employee",
    businessName = "Business Name",
    businessType = "Business Type",
    businessAddress = "Business Address",
    phoneNumber = "Phone Number",
    mainBranchName = "Main Branch Name",
    ownerName = "Owner Name",
    preloadDemoData = "Pre-load Demo Mart products",
    preloadDemoDesc = "Coca-Cola (5), Drinking Water (10), Instant Noodles (20)",
    createBusinessBtn = "Launch Business",
    quickDemoBtn = "Quick Start Demo Mart",
    joinBusinessIdLabel = "Business ID",
    joinBusinessHint = "Enter Business ID shared by the shop owner",
    joinBusinessBtn = "Join Business",

    todaySales = "Today's Sales",
    totalTransactions = "Transactions",
    productsInStock = "Units in Stock",
    lowStockProducts = "Low Stock",
    outOfStockProducts = "Out of Stock",
    dailySalesSummary = "Daily Sales Summary",
    last7Days = "Last 7 Days",
    quickActions = "Quick Actions",
    openPos = "Open POS",
    scanBarcode = "Scan Barcode",
    addProduct = "Add Product",
    stockAlerts = "Inventory Alerts",
    allStockHealthy = "All products are well stocked",
    demoWalkthroughTitle = "Live Inventory Test Ready",
    demoWalkthroughDesc = "Sell 1 Coca-Cola (stock 5) and verify automatic atomic deduction to 4",
    startDemoCheckout = "Open POS Checkout",

    productsTitle = "Product Catalog",
    searchProductsHint = "Search by name, SKU, or barcode...",
    allCategories = "All",
    editProduct = "Edit Product",
    deleteProduct = "Delete",
    archiveProduct = "Archive",
    restoreProduct = "Restore",
    showArchivedFilter = "Archived",
    productDetailTitle = "Product Details",
    unitLabel = "Unit (e.g. pcs, bottle)",
    variantsLabel = "Variants (comma-separated)",
    variantsHint = "e.g. 330ml, 500ml",
    profitMarginLabel = "Profit / Unit",
    productName = "Product Name",
    skuLabel = "SKU",
    barcodeLabel = "Barcode",
    categoryLabel = "Category",
    purchasePriceMmk = "Purchase Price (MMK)",
    sellingPriceMmk = "Selling Price (MMK)",
    stockQuantityLabel = "Current Stock Qty",
    minStockAlertLabel = "Low Stock Alert Level",
    pickProductPhoto = "Choose Product Photo",
    saveProduct = "Save Product",
    cancel = "Cancel",
    confirm = "Confirm",
    deleteConfirmMsg = "Delete this product from catalog?",
    ownerOnlyNotice = "Only business owners can modify catalog items",
    noProductsFound = "No products found",
    productFoundTitle = "Product Matched",
    addToCart = "Add to Cart",

    scannerTitle = "Barcode Scanner",
    scannerSubtitle = "Scan EAN-13, EAN-8, UPC, Code 128, Code 39 & QR codes",
    cameraPermissionTitle = "Camera Access Needed",
    cameraPermissionDesc = "Allow camera access to scan product barcodes directly with your device.",
    grantCameraPermission = "Enable Camera",
    cameraUnavailableMsg = "Live camera unavailable on this device/emulator — use manual entry or demo scan below.",
    manualBarcodeLabel = "Manual Barcode Entry",
    manualBarcodeHint = "e.g. 5449000000996",
    lookupBarcodeBtn = "Lookup",
    quickTestCokeScan = "Simulate Scan: Coca-Cola (5449000000996)",
    continuousScanActive = "Continuous scanning ready",
    barcodeNotFoundPrompt = "No product matched this barcode",
    addNewWithBarcode = "Add Product with Barcode",
    scannedAddedToCart = "Added to cart",

    posTitle = "POS Checkout",
    cartTitle = "Shopping Cart",
    emptyCartTitle = "Cart is empty",
    emptyCartDesc = "Tap products or scan barcodes to build a sale",
    subtotal = "Subtotal",
    discount = "Discount (MMK)",
    taxLabel = "Tax",
    serviceChargeLabel = "Service Charge",
    total = "Total",
    checkoutBtn = "Checkout",
    paymentTitle = "Complete Payment",
    cashPayment = "Cash",
    bankQrPayment = "Bank/QR",
    splitPayment = "Split",
    splitCashPartLabel = "Cash Portion (MMK)",
    splitBankQrPartLabel = "Bank/QR Portion (MMK)",
    splitInvalidMsg = "Enter positive Cash and Bank/QR amounts covering the total (Bank/QR <= Total)",
    cashReceived = "Cash Tendered (MMK)",
    changeDue = "Change",
    exactAmount = "Exact",
    paymentRefLabel = "Bank / QR Reference",
    paymentRefHint = "KBZPay / WavePay / AYA Pay ref no.",
    completeSaleBtn = "Confirm Sale & Issue Receipt",
    processingSale = "Confirming sale & updating inventory...",
    insufficientStockMsg = "Not enough stock available",
    insufficientCashMsg = "Cash tendered is less than total",
    saleCompletedTitle = "Sale Confirmed & Stock Deducted",
    receiptNumberLabel = "Receipt No.",
    sharePdf = "Share PDF",
    shareImage = "Share Image",
    done = "Done",

    inventoryTitle = "Inventory Control",
    stockListTab = "Stock Levels",
    movementsTab = "Movement Log",
    allFilter = "All",
    lowStockFilter = "Low Stock",
    outOfStockFilter = "Out of Stock",
    inStockBadge = "In Stock",
    lowStockBadge = "Low Stock",
    outOfStockBadge = "Out of Stock",
    restockBtn = "Restock",
    adjustBtn = "Adjust",
    restockDialogTitle = "Restock Inventory",
    addQuantityLabel = "Quantity to Add",
    adjustDialogTitle = "Adjust Stock Level",
    newStockQtyLabel = "New Stock Quantity",
    noteOptionalLabel = "Reason / Note (Optional)",
    movementInitial = "Initial",
    movementSale = "Sale",
    movementRestock = "Restock",
    movementAdjustment = "Adjustment",
    movementRefund = "Refund",
    noMovementsYet = "No stock movements recorded yet",

    salesHistoryTitle = "Sales History",
    statusCompleted = "Completed",
    statusPartiallyRefunded = "Partial Refund",
    statusRefunded = "Refunded",
    processRefund = "Refund & Restore Stock",
    refundConfirmTitle = "Select Returned Quantities",
    refundConfirmDesc = "Only the exact returned quantities below will be restored to inventory atomically.",
    refundReasonLabel = "Refund Reason",
    refundQtyRemaining = "Refundable",
    refundSelectItemsHint = "Select at least 1 unit to return",
    noSalesYet = "No sales recorded yet",
    itemsUnit = "pcs",
    cashierLabel = "Cashier",

    settingsTitle = "Business & Settings",
    businessProfileSection = "Business Profile",
    taxRatePercentLabel = "Tax Rate (%)",
    serviceChargePercentLabel = "Service Charge (%)",
    branchesSection = "Branches",
    addBranch = "Add Branch",
    branchName = "Branch Name",
    mainBranchTag = "Main Branch",
    staffSection = "Team & Invites",
    inviteEmployee = "Invite Employee",
    employeeEmailLabel = "Employee Google Email",
    shareBusinessIdNote = "Share this Business ID with invited employees",
    preferencesSection = "Preferences",
    languageLabel = "Language",
    darkModeLabel = "Dark Theme",
    saveChanges = "Save Changes",
    savedSuccess = "Saved successfully",

    cashPaymentCardTitle = "CASH PAYMENT",
    cashPaymentCardSubtitle = "Enter cash received, calculate change & issue receipt immediately",
    mmQrPaymentCardTitle = "MYANMAR MM QR PAYMENT",
    mmQrPaymentCardSubtitle = "Display merchant MM QR code & complete after owner verification",
    mmQrNotConfiguredMsg = "MM QR has not been configured by the business owner.",
    cashConfirmStepTitle = "Confirm Cash Payment",
    cashConfirmBtn = "ငွေပေးချေပြီးကြောင်း အတည်ပြုမည် • Confirm Cash",
    cashReviewStepBtn = "Review & Confirm Cash",
    mmQrHeaderSubtitle = "Myanmar MM QR Payment",
    mmQrScanInstruction = "သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။",
    mmQrEnlargeBtn = "Enlarge QR",
    mmQrReturnCheckoutBtn = "Return to Checkout",
    mmQrConfirmReceivedBtn = "ငွေပေးချေပြီးကြောင်း အတည်ပြုမည်",
    mmQrConfirmDialogTitle = "Confirm MM QR Payment Received",
    mmQrConfirmDialogMessage = "ဝယ်သူထံမှ ငွေပေးချေမှုကို အမှန်တကယ် လက်ခံရရှိပြီးပြီလား?",
    mmQrConfirmSuccessMsg = "MM QR payment confirmed & inventory deducted",
    mmQrOwnerOnlyConfirmNote = "Only the business owner or an authorized manager can confirm MM QR receipt",
    mmQrStaticManualNote = "Static merchant QR • Manually verify funds in your banking app before confirming",
    mmQrPendingBadge = "PENDING CONFIRMATION",
    mmQrOfflineQueuedBadge = "OFFLINE QUEUED",
    mmQrOfflineQueuedMsg = "Saved offline as Pending Confirmation (not yet completed)",
    mmQrSettingsTitle = "MM QR Payment Settings",
    mmQrSettingsSubtitle = "Upload, preview, replace or remove merchant MM QR images per branch",
    mmQrConfiguredBadge = "MM QR Configured",
    mmQrNotSetBadge = "Not Configured",
    mmQrUploadGalleryBtn = "Upload from Gallery",
    mmQrCaptureCameraBtn = "Capture with Camera",
    mmQrReplaceBtn = "Replace QR Image",
    mmQrRemoveBtn = "Remove QR Image",
    mmQrRemoveConfirmMsg = "Remove the merchant MM QR image for this branch?",
    mmQrBranchScopeLabel = "MM QR Branch Scope",
    mmQrDefaultBranchScope = "Business Default (All Branches)",
    mmQrUploadSuccessMsg = "Merchant MM QR image saved securely",
    mmQrRemovedSuccessMsg = "Merchant MM QR image removed",
    mmQrUploadingMsg = "Uploading merchant MM QR image...",
    pendingMmQrTitle = "Pending MM QR Payments",
    pendingMmQrEmpty = "No pending MM QR payments",
    pendingMmQrCancelBtn = "Cancel Payment",
    pendingMmQrCancelSuccessMsg = "Pending MM QR payment cancelled",
    pendingMmQrOpenQrBtn = "Show QR",
    pendingMmQrSyncOfflineBtn = "Sync Offline Pending",
    pendingMmQrSyncedMsg = "Synced offline pending payments",
    pendingDurationLabel = "Waiting",
    statusPendingConfirmation = "Pending",
    statusCancelled = "Cancelled",
    statusExpired = "Expired",
    dailyCashSalesLabel = "Cash Sales",
    dailyMmQrSalesLabel = "MM QR Sales",
    dailyCompletedSalesLabel = "Completed Total",
    dailyPendingMmQrLabel = "Pending MM QR",
    dailyCancelledLabel = "Cancelled",
    dailyRefundsLabel = "Refunds"
)

val LocalPosStrings = compositionLocalOf { MyanmarPosStrings }

fun stringsFor(language: AppLanguage): PosStrings = when (language) {
    AppLanguage.MY -> MyanmarPosStrings
    AppLanguage.EN -> EnglishPosStrings
}

fun formatMmk(amount: Long): String {
    val formatter = NumberFormat.getNumberInstance(Locale.US)
    return "${formatter.format(amount)} MMK"
}

fun formatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    return sdf.format(date)
}

fun formatShortTime(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    val sdf = SimpleDateFormat("hh:mm a", Locale.US)
    return sdf.format(date)
}
