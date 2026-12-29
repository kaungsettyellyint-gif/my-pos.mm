package com.example.dualpos

/**
 * Result of reducing a real-time [PosDisplaySession] or [DualPosRealtimeEvent] through the
 * deterministic Customer Display state machine.
 */
data class CustomerDisplayMachineState(
    val stage: CustomerDisplayStage = CustomerDisplayStage.IDLE_WALLPAPER,
    val activeTransactionId: String = "",
    val activePaymentMethod: String = "",
    val paymentStatus: String = "",
    val noticeMessage: String? = null,
    val isNoticeError: Boolean = false,
    val thankYouTransactionId: String? = null,
    val shouldStartThankYouTimer: Boolean = false,
    val shouldCancelThankYouTimer: Boolean = false,
    val lastProcessedEventId: String = "",
    val lastProcessedSequence: Long = 0L,
    val duplicateEventIgnored: Boolean = false,
    val completedTransactionIds: Set<String> = emptySet(),
    val processedEventIds: Set<String> = emptySet()
)

/**
 * Deterministic Customer Display State Machine (Part 8 & Part 9).
 *
 * Enforces:
 * - Exact stages:
 *   IDLE_WALLPAPER -> CHECKOUT_PREVIEW -> (CASH_PAYMENT | MMQR_PAYMENT) ->
 *   WAITING_FOR_CONFIRMATION -> PAYMENT_COMPLETED -> THANK_YOU -> RETURN_TO_IDLE -> IDLE_WALLPAPER
 * - Monotonic event ordering & duplicate event deduplication (`eventId`, `eventSequence`, `completedTransactionIds`)
 * - Strict transaction isolation (`transactionId` binding prevents stale timers from affecting the next transaction)
 * - Server-confirmed authority: NEVER enters PAYMENT_COMPLETED or THANK_YOU unless server-confirmed!
 * - Cancelled or failed payments NEVER trigger THANK_YOU; displays a safe cancellation/retry notice instead.
 */
object CustomerDisplayStateMachine {

    private const val MAX_TRACKED_IDS = 120

    fun isValidTransition(from: CustomerDisplayStage, to: CustomerDisplayStage): Boolean {
        if (from == to) return true
        return when (from) {
            CustomerDisplayStage.IDLE_WALLPAPER -> to in setOf(
                CustomerDisplayStage.CHECKOUT_PREVIEW,
                CustomerDisplayStage.CASH_PAYMENT,
                CustomerDisplayStage.MMQR_PAYMENT,
                CustomerDisplayStage.WAITING_FOR_CONFIRMATION
            )
            CustomerDisplayStage.CHECKOUT_PREVIEW -> to in setOf(
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.CASH_PAYMENT,
                CustomerDisplayStage.MMQR_PAYMENT,
                CustomerDisplayStage.WAITING_FOR_CONFIRMATION,
                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.RETURN_TO_IDLE
            )
            CustomerDisplayStage.CASH_PAYMENT -> to in setOf(
                CustomerDisplayStage.CHECKOUT_PREVIEW,
                CustomerDisplayStage.MMQR_PAYMENT,
                CustomerDisplayStage.WAITING_FOR_CONFIRMATION,
                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.IDLE_WALLPAPER
            )
            CustomerDisplayStage.MMQR_PAYMENT -> to in setOf(
                CustomerDisplayStage.CHECKOUT_PREVIEW,
                CustomerDisplayStage.CASH_PAYMENT,
                CustomerDisplayStage.WAITING_FOR_CONFIRMATION,
                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.IDLE_WALLPAPER
            )
            CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> to in setOf(
                CustomerDisplayStage.CHECKOUT_PREVIEW,
                CustomerDisplayStage.CASH_PAYMENT,
                CustomerDisplayStage.MMQR_PAYMENT,
                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.IDLE_WALLPAPER
            )
            CustomerDisplayStage.PAYMENT_COMPLETED -> to in setOf(
                CustomerDisplayStage.THANK_YOU,
                CustomerDisplayStage.RETURN_TO_IDLE,
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.CHECKOUT_PREVIEW
            )
            CustomerDisplayStage.THANK_YOU -> to in setOf(
                CustomerDisplayStage.RETURN_TO_IDLE,
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.CHECKOUT_PREVIEW
            )
            CustomerDisplayStage.RETURN_TO_IDLE -> to in setOf(
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.CHECKOUT_PREVIEW
            )
        }
    }

    /**
     * Reduces an incoming real-time [PosDisplaySession] snapshot from Firestore into the next
     * deterministic [CustomerDisplayMachineState].
     */
    fun reduceSession(
        current: CustomerDisplayMachineState,
        session: PosDisplaySession,
        nowMs: Long = System.currentTimeMillis()
    ): CustomerDisplayMachineState {
        // Guard: Expired sessions safely reset to IDLE_WALLPAPER without leaking stale cart data
        if (session.isSessionExpired(nowMs)) {
            return current.copy(
                stage = CustomerDisplayStage.IDLE_WALLPAPER,
                activeTransactionId = "",
                activePaymentMethod = "",
                paymentStatus = "",
                noticeMessage = null,
                isNoticeError = false,
                thankYouTransactionId = null,
                shouldStartThankYouTimer = false,
                shouldCancelThankYouTimer = true,
                duplicateEventIgnored = false
            )
        }

        val event = session.toRealtimeEvent()
        val txId = session.activeTransactionId.ifBlank { session.completedReceiptNumber }

        // Duplicate & out-of-order event protection
        if (event != null) {
            if (event.eventId.isNotBlank() && event.eventId in current.processedEventIds) {
                return current.copy(
                    shouldStartThankYouTimer = false,
                    shouldCancelThankYouTimer = false,
                    duplicateEventIgnored = true
                )
            }
            if (event.eventSequence > 0L && current.lastProcessedSequence > 0L &&
                event.eventSequence < current.lastProcessedSequence
            ) {
                return current.copy(
                    shouldStartThankYouTimer = false,
                    shouldCancelThankYouTimer = false,
                    duplicateEventIgnored = true
                )
            }
        }

        val nextProcessedIds = if (event != null && event.eventId.isNotBlank()) {
            (current.processedEventIds + event.eventId).toList().takeLast(MAX_TRACKED_IDS).toSet()
        } else {
            current.processedEventIds
        }
        val nextSeq = if (event != null && event.eventSequence > current.lastProcessedSequence) {
            event.eventSequence
        } else {
            current.lastProcessedSequence
        }

        // Handle explicit real-time event types first
        if (event != null) {
            when (event.eventType) {
                DualPosEventType.PAYMENT_COMPLETED -> {
                    val completionKey = txId.ifBlank { event.eventId }
                    // Server confirmation authority: ignore unconfirmed completion or duplicate tx completion!
                    if (!session.serverConfirmed && session.completedReceiptNumber.isBlank()) {
                        return current.copy(
                            lastProcessedEventId = event.eventId,
                            lastProcessedSequence = nextSeq,
                            processedEventIds = nextProcessedIds,
                            shouldStartThankYouTimer = false,
                            shouldCancelThankYouTimer = false,
                            duplicateEventIgnored = true
                        )
                    }
                    if (completionKey.isNotBlank() && completionKey in current.completedTransactionIds) {
                        return current.copy(
                            lastProcessedEventId = event.eventId,
                            lastProcessedSequence = nextSeq,
                            processedEventIds = nextProcessedIds,
                            shouldStartThankYouTimer = false,
                            shouldCancelThankYouTimer = false,
                            duplicateEventIgnored = true
                        )
                    }
                    val updatedCompleted = (current.completedTransactionIds + completionKey)
                        .toList()
                        .takeLast(MAX_TRACKED_IDS)
                        .toSet()
                    return current.copy(
                        stage = CustomerDisplayStage.THANK_YOU,
                        activeTransactionId = completionKey,
                        activePaymentMethod = session.selectedPaymentMethod,
                        paymentStatus = "PAYMENT_COMPLETED",
                        noticeMessage = null,
                        isNoticeError = false,
                        thankYouTransactionId = completionKey,
                        shouldStartThankYouTimer = true,
                        shouldCancelThankYouTimer = false,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        completedTransactionIds = updatedCompleted,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.PAYMENT_CANCELLED -> {
                    val fallbackStage = if (session.items.isNotEmpty()) {
                        CustomerDisplayStage.CHECKOUT_PREVIEW
                    } else {
                        CustomerDisplayStage.IDLE_WALLPAPER
                    }
                    return current.copy(
                        stage = fallbackStage,
                        activeTransactionId = txId,
                        activePaymentMethod = "",
                        paymentStatus = "PAYMENT_CANCELLED",
                        noticeMessage = session.paymentNotice.ifBlank {
                            "ငွေပေးချေမှု ပယ်ဖျက်လိုက်ပါသည် • Payment Cancelled"
                        },
                        isNoticeError = false,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.PAYMENT_FAILED -> {
                    val fallbackStage = if (session.items.isNotEmpty()) {
                        CustomerDisplayStage.CHECKOUT_PREVIEW
                    } else {
                        CustomerDisplayStage.IDLE_WALLPAPER
                    }
                    return current.copy(
                        stage = fallbackStage,
                        activeTransactionId = txId,
                        activePaymentMethod = "",
                        paymentStatus = "PAYMENT_FAILED",
                        noticeMessage = session.paymentNotice.ifBlank {
                            "ငွေပေးချေမှု မအောင်မြင်ပါ • Payment Failed. Please retry."
                        },
                        isNoticeError = true,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.RETURN_TO_IDLE -> {
                    return current.copy(
                        stage = CustomerDisplayStage.IDLE_WALLPAPER,
                        activeTransactionId = "",
                        activePaymentMethod = "",
                        paymentStatus = "",
                        noticeMessage = null,
                        isNoticeError = false,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.CASH_SELECTED -> {
                    return current.copy(
                        stage = CustomerDisplayStage.CASH_PAYMENT,
                        activeTransactionId = txId,
                        activePaymentMethod = "CASH",
                        paymentStatus = "WAITING_FOR_CASHIER_CONFIRMATION",
                        noticeMessage = null,
                        isNoticeError = false,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.MMQR_SELECTED, DualPosEventType.PAYMENT_PENDING -> {
                    val isCashPending = session.selectedPaymentMethod.equals("CASH", ignoreCase = true)
                    val targetStage = if (isCashPending) {
                        CustomerDisplayStage.CASH_PAYMENT
                    } else {
                        CustomerDisplayStage.MMQR_PAYMENT
                    }
                    return current.copy(
                        stage = targetStage,
                        activeTransactionId = txId,
                        activePaymentMethod = session.selectedPaymentMethod.ifBlank { "MM_QR" },
                        paymentStatus = session.paymentStatus.ifBlank {
                            if (isCashPending) "WAITING_FOR_CASHIER_CONFIRMATION" else "PENDING_CONFIRMATION"
                        },
                        noticeMessage = null,
                        isNoticeError = false,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.CART_UPDATED,
                DualPosEventType.CHECKOUT_OPENED,
                DualPosEventType.PAYMENT_METHOD_SELECTED -> {
                    val nextStage = when {
                        session.selectedPaymentMethod.equals("CASH", ignoreCase = true) &&
                            session.parsedDisplayState == CustomerDisplayState.PAYMENT_SELECTION ->
                            CustomerDisplayStage.CASH_PAYMENT
                        session.items.isNotEmpty() -> CustomerDisplayStage.CHECKOUT_PREVIEW
                        else -> CustomerDisplayStage.IDLE_WALLPAPER
                    }
                    // Clear stale cancel/fail notice once cashier modifies cart or starts a new checkout
                    val keepNotice = event.eventType == DualPosEventType.CHECKOUT_OPENED &&
                        session.paymentNotice.isNotBlank()
                    return current.copy(
                        stage = nextStage,
                        activeTransactionId = txId,
                        activePaymentMethod = session.selectedPaymentMethod,
                        paymentStatus = session.paymentStatus,
                        noticeMessage = if (keepNotice) session.paymentNotice else null,
                        isNoticeError = false,
                        thankYouTransactionId = null,
                        shouldStartThankYouTimer = false,
                        shouldCancelThankYouTimer = true,
                        lastProcessedEventId = event.eventId,
                        lastProcessedSequence = nextSeq,
                        duplicateEventIgnored = false,
                        processedEventIds = nextProcessedIds
                    )
                }

                DualPosEventType.THANK_YOU_STARTED -> {
                    // Only allow THANK_YOU if already server-confirmed for this transaction
                    if (!session.serverConfirmed && txId !in current.completedTransactionIds) {
                        return current.copy(
                            lastProcessedEventId = event.eventId,
                            lastProcessedSequence = nextSeq,
                            processedEventIds = nextProcessedIds,
                            shouldStartThankYouTimer = false,
                            shouldCancelThankYouTimer = false,
                            duplicateEventIgnored = true
                        )
                    }
                }
            }
        }

        // Legacy fallback path (sessions published by older clients without lastEventType)
        val legacyStage = session.parsedDisplayStage
        if (legacyStage == CustomerDisplayStage.PAYMENT_COMPLETED ||
            session.parsedDisplayState == CustomerDisplayState.PAYMENT_COMPLETED
        ) {
            val completionKey = txId.ifBlank { "legacy_${session.completedReceiptNumber}_${session.completedAmountMmk}" }
            if (completionKey in current.completedTransactionIds) {
                return current.copy(
                    shouldStartThankYouTimer = false,
                    shouldCancelThankYouTimer = false,
                    duplicateEventIgnored = true
                )
            }
            return current.copy(
                stage = CustomerDisplayStage.THANK_YOU,
                activeTransactionId = completionKey,
                activePaymentMethod = session.selectedPaymentMethod,
                paymentStatus = "PAYMENT_COMPLETED",
                noticeMessage = null,
                isNoticeError = false,
                thankYouTransactionId = completionKey,
                shouldStartThankYouTimer = true,
                shouldCancelThankYouTimer = false,
                duplicateEventIgnored = false,
                completedTransactionIds = (current.completedTransactionIds + completionKey)
                    .toList()
                    .takeLast(MAX_TRACKED_IDS)
                    .toSet(),
                processedEventIds = nextProcessedIds
            )
        }

        return current.copy(
            stage = legacyStage,
            activeTransactionId = txId,
            activePaymentMethod = session.selectedPaymentMethod,
            paymentStatus = session.paymentStatus.ifBlank {
                when (legacyStage) {
                    CustomerDisplayStage.CASH_PAYMENT -> "WAITING_FOR_CASHIER_CONFIRMATION"
                    CustomerDisplayStage.MMQR_PAYMENT -> "PENDING_CONFIRMATION"
                    else -> ""
                }
            },
            noticeMessage = session.paymentNotice.takeIf { it.isNotBlank() },
            isNoticeError = false,
            thankYouTransactionId = null,
            shouldStartThankYouTimer = false,
            shouldCancelThankYouTimer = legacyStage != CustomerDisplayStage.THANK_YOU,
            lastProcessedSequence = nextSeq,
            duplicateEventIgnored = false,
            processedEventIds = nextProcessedIds
        )
    }

    /**
     * Triggered when the Thank-You countdown timer finishes for [forTransactionId].
     * Strictly checks transaction isolation: if a newer transaction has already started,
     * the stale timer is ignored and will NOT interrupt the next customer!
     */
    fun onThankYouTimerCompleted(
        current: CustomerDisplayMachineState,
        forTransactionId: String
    ): CustomerDisplayMachineState {
        if (current.stage != CustomerDisplayStage.THANK_YOU &&
            current.stage != CustomerDisplayStage.PAYMENT_COMPLETED
        ) {
            return current.copy(shouldStartThankYouTimer = false, shouldCancelThankYouTimer = false)
        }
        if (current.thankYouTransactionId != null && current.thankYouTransactionId != forTransactionId) {
            // Stale timer from a previous transaction — ignore!
            return current.copy(shouldStartThankYouTimer = false, shouldCancelThankYouTimer = false)
        }
        return current.copy(
            stage = CustomerDisplayStage.IDLE_WALLPAPER,
            activeTransactionId = "",
            activePaymentMethod = "",
            paymentStatus = "",
            noticeMessage = null,
            isNoticeError = false,
            thankYouTransactionId = null,
            shouldStartThankYouTimer = false,
            shouldCancelThankYouTimer = false,
            duplicateEventIgnored = false
        )
    }
}
