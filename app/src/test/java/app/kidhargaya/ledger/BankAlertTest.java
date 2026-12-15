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

    @Test public void iciciDebitCanMentionTheRecipientCredit() {
        BankAlert.Reading reading = BankAlert.read("ICICI Bank Acct XX123 debited for Rs 261.80 on 07-Dec-26; "
                + "Demo Merchant credited. UPI:123456789012. Call 18001234 for dispute. SMS BLOCK 123 to 9000000000.");
        BankAlert alert = reading.alert();
        assertNotNull(alert);
        assertEquals(26_180, alert.paise);
        assertFalse(alert.income);
        assertEquals("123456789012", alert.reference);
        assertEquals("Debit  −₹261.80", reading.guidance());
    }

    @Test public void creditCanMentionDebitedSenderAndDisputeFooter() {
        BankAlert alert = BankAlert.parse("Rs. 250 credited to your account from DEMO payer debited. Don't pay anyone. "
                + "Never share OTP. UPI Ref 555777888999.");
        assertNotNull(alert);
        assertTrue(alert.income);
        assertEquals(25_000, alert.paise);
    }

    @Test public void balanceAndCreditLimitDoNotCompeteWithTheTransactionAmount() {
        BankAlert alert = BankAlert.parse("Bal: INR 10,000.50. Rs 199.90 spent on card. Available credit limit Rs. 12,000.");
        assertNotNull(alert);
        assertEquals(19_990, alert.paise);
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

    @Test public void sourceMessageKeepsLineBreaksAndTheBankFooter() {
        String body = "  INR 250 debited from A/c XX1234 via UPI.\r\nUPI Ref 123456789012.\nNever share OTP.  ";
        BankAlert alert = BankAlert.parse(body);
        assertNotNull(alert);
        assertEquals(25_000, alert.paise);
        assertEquals(body, alert.sourceBody);
    }

    @Test public void senderMatchingRequiresAListedBankHandle() {
        assertTrue(BankAlert.supportedSender("VM-HDFCBK"));
        assertTrue(BankAlert.supportedSender("AD-SBIINB-T"));
        assertTrue(BankAlert.supportedSender("VM-ICICIT-S"));
        assertTrue(BankAlert.supportedSender("AD-NEWBNK-T"));
        assertFalse(BankAlert.supportedSender("AD-NEWBNK-P"));
        assertFalse(BankAlert.supportedSender("1234567890"));
        assertFalse(BankAlert.supportedSender("fake-HDFCBK"));
    }
}
