package app.kidhargaya.ledger;

import org.junit.Test;

import static org.junit.Assert.*;

public class BankAlertTest {
    @Test public void usesTransactionAmountInsteadOfAvailableBalance() {
        BankAlert alert = BankAlert.parse(BankAlert.SAMPLE);
        assertNotNull(alert);
        assertEquals(42_850, alert.paise);
        assertFalse(alert.income);
        assertEquals("602938475612", alert.reference);
    }

    @Test public void parsesCreditAndIndianDigitGrouping() {
        BankAlert alert = BankAlert.parse("Your A/c XX8888 credited with INR 1,25,001.07 via NEFT. UTR TEST9289132");
        assertNotNull(alert);
        assertEquals(12_500_107, alert.paise);
        assertTrue(alert.income);
    }

    @Test public void creditCardSpendIsADebit() {
        BankAlert alert = BankAlert.parse("Rs.499 spent on XX1234 Credit Card. Txn ID DEMO5555");
        assertNotNull(alert);
        assertEquals(49_900, alert.paise);
        assertFalse(alert.income);
    }

    @Test public void rejectsOtpFailedChargesAndRequests() {
        assertNull(BankAlert.parse("OTP 123456 for UPI. INR 2,000 will be debited from your account."));
        assertNull(BankAlert.parse("UPI failed: Rs.500 debited from account XX0012."));
        assertNull(BankAlert.parse("A payment of INR 900 is due and will be debited from your card."));
        assertNull(BankAlert.parse("UPI request to pay INR 500 received for your account."));
    }

    @Test public void rejectsAmbiguityAndInvalidAmounts() {
        assertNull(BankAlert.parse("Rs.500 debited from a/c XX1234 and Rs.20 fee charged."));
        assertNull(BankAlert.parse("Rs.5.123 debited from A/c XX1234"));
        assertNull(BankAlert.parse("Rs.50,55 debited from A/c XX1234"));
        assertNull(BankAlert.parse("Rs.83 debited and Rs.83 credited to account XX1234"));
    }

    @Test public void dedupesTheSameReferenceButPreservesAReversal() {
        BankAlert debit = BankAlert.parse(BankAlert.SAMPLE);
        BankAlert repeated = BankAlert.parse("UPI: INR 428.50 debited from account XX9988. RRN 602938475612.");
        BankAlert reversal = BankAlert.parse("Rs.428.50 credited to your account via UPI. Ref 602938475612.");
        assertEquals(debit.key, repeated.key);
        assertNotEquals(debit.key, reversal.key);
    }

    @Test public void rawDuplicateIgnoresCaseAndExtraSpaces() {
        BankAlert first = BankAlert.parse("Rs 50 debited from your A/c.");
        BankAlert second = BankAlert.parse("RS 50  debited from your a/c.");
        assertEquals(first.key, second.key);
        assertFalse(first.key.contains("debited"));
    }

    @Test public void senderMatchingRequiresAListedBankHandle() {
        assertTrue(BankAlert.supportedSender("VM-HDFCBK"));
        assertTrue(BankAlert.supportedSender("AD-SBIINB-T"));
        assertFalse(BankAlert.supportedSender("1234567890"));
        assertFalse(BankAlert.supportedSender("fake-HDFCBK"));
    }
}
