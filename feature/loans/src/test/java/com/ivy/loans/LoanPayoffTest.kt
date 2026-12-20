package com.ivy.loans

import com.ivy.data.model.LoanType
import com.ivy.legacy.datamodel.Loan
import com.ivy.loans.loan.data.DisplayLoan
import com.ivy.loans.loan.toLoanPayoffSeed
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoanPayoffTest {
    private fun display(type: LoanType, total: Double, paid: Double, currency: String? = "AED") = DisplayLoan(
        loan = Loan(name = "Car loan", amount = total, type = type),
        loanTotalAmount = total,
        amountPaid = paid,
        currencyCode = currency,
    )

    @Test
    fun `borrowed loan with outstanding balance seeds a manual payoff comparison`() {
        val seed = display(LoanType.BORROW, 9000.0, 2500.0).toLoanPayoffSeed("USD")

        assertEquals("Car loan", seed?.name)
        assertEquals(BigDecimal("6500.00"), seed?.outstandingBalance?.setScale(2))
        assertEquals("AED", seed?.currency)
    }

    @Test
    fun `lent money and repaid loans are not offered as payoff debts`() {
        assertNull(display(LoanType.LEND, 9000.0, 2500.0).toLoanPayoffSeed("AED"))
        assertNull(display(LoanType.BORROW, 9000.0, 9000.0).toLoanPayoffSeed("AED"))
    }

    @Test
    fun `missing loan currency falls back to the wallet reporting currency`() {
        val seed = display(LoanType.BORROW, 9000.0, 0.0, null).toLoanPayoffSeed("USD")
        assertEquals("USD", seed?.currency)
    }
}
