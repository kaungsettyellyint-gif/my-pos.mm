package com.example.data

/**
 * Pure integer Myanmar Kyat (MMK) pricing and payment settlement calculator.
 * Avoids floating-point arithmetic completely to guarantee deterministic rounding.
 */
data class CheckoutTotals(
    val subtotalMmk: Long,
    val discountMmk: Long,
    val taxableBaseMmk: Long,
    val taxMmk: Long,
    val serviceChargeMmk: Long,
    val totalMmk: Long
)

data class PaymentSettlement(
    val cashReceivedMmk: Long,
    val splitCashMmk: Long,
    val splitBankQrMmk: Long,
    val changeMmk: Long
)

object PosPricingCalculator {

    fun calculateTotals(
        subtotalMmk: Long,
        discountMmk: Long,
        taxRatePercent: Long = 0L,
        serviceChargePercent: Long = 0L
    ): CheckoutTotals {
        val safeSubtotal = subtotalMmk.coerceAtLeast(0L)
        val safeDiscount = discountMmk.coerceIn(0L, safeSubtotal)
        val taxableBase = safeSubtotal - safeDiscount
        val safeTaxRate = taxRatePercent.coerceIn(0L, 50L)
        val safeServiceRate = serviceChargePercent.coerceIn(0L, 50L)

        // Half-up exact integer percentage math (no Float/Double)
        val taxMmk = ((taxableBase * safeTaxRate) + 50L) / 100L
        val serviceChargeMmk = ((taxableBase * safeServiceRate) + 50L) / 100L
        val totalMmk = taxableBase + taxMmk + serviceChargeMmk

        return CheckoutTotals(
            subtotalMmk = safeSubtotal,
            discountMmk = safeDiscount,
            taxableBaseMmk = taxableBase,
            taxMmk = taxMmk,
            serviceChargeMmk = serviceChargeMmk,
            totalMmk = totalMmk
        )
    }

    fun validatePayment(
        method: PaymentMethod,
        totalMmk: Long,
        cashReceivedMmk: Long,
        splitCashMmk: Long = 0L,
        splitBankQrMmk: Long = 0L
    ): PaymentSettlement {
        require(totalMmk >= 0L) { "Total amount cannot be negative" }
        return when (method) {
            PaymentMethod.CASH -> {
                require(cashReceivedMmk >= totalMmk) {
                    "Cash received ($cashReceivedMmk MMK) is less than total ($totalMmk MMK)"
                }
                PaymentSettlement(
                    cashReceivedMmk = cashReceivedMmk,
                    splitCashMmk = 0L,
                    splitBankQrMmk = 0L,
                    changeMmk = cashReceivedMmk - totalMmk
                )
            }
            PaymentMethod.MM_QR,
            PaymentMethod.BANK_QR -> {
                PaymentSettlement(
                    cashReceivedMmk = totalMmk,
                    splitCashMmk = 0L,
                    splitBankQrMmk = 0L,
                    changeMmk = 0L
                )
            }
            PaymentMethod.SPLIT -> {
                require(splitCashMmk > 0L && splitBankQrMmk > 0L) {
                    "Split payment requires positive Cash and Bank/QR amounts"
                }
                val combined = splitCashMmk + splitBankQrMmk
                require(combined >= totalMmk) {
                    "Split payment total ($combined MMK) is less than sale total ($totalMmk MMK)"
                }
                require(splitBankQrMmk <= totalMmk) {
                    "Bank/QR portion ($splitBankQrMmk MMK) cannot exceed sale total ($totalMmk MMK)"
                }
                PaymentSettlement(
                    cashReceivedMmk = combined,
                    splitCashMmk = splitCashMmk,
                    splitBankQrMmk = splitBankQrMmk,
                    changeMmk = combined - totalMmk
                )
            }
        }
    }
}
