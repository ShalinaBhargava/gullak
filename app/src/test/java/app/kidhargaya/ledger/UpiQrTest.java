package app.kidhargaya.ledger;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class UpiQrTest {
    @Test public void signedDynamicQrPreservesFieldsAndPrefillsAmount() {
        String payload = "upi://pay?pa=shop%40bank&pn=Demo%20Shop&tr=abc123&am=261.80&cu=INR&sign=ABC%2B123";
        UpiQr qr = UpiQr.parse(payload);
        assertEquals("shop@bank", qr.address());
        assertEquals("Demo Shop", qr.name());
        assertEquals(26_180, qr.paise());
        assertEquals(payload, qr.handoffPayload(26_180, "new-ref"));
    }

    @Test public void unsignedStaticQrCanFillAnAmountWithoutDroppingOtherFields() {
        UpiQr qr = UpiQr.parse("upi://pay?pa=shop%40bank&am=0.00&mc=1234&cu=INR");
        assertEquals("shop@bank", qr.name());
        assertEquals(0, qr.paise());
        assertEquals("upi://pay?pa=shop%40bank&mc=1234&pn=shop%40bank&tr=new-ref&am=10.10&cu=INR",
                qr.handoffPayload(1010, "new-ref"));
    }

    @Test public void signedStaticQrRemainsUnchanged() {
        String payload = "upi://pay?pa=shop%40bank&pn=Demo&cu=INR&sign=ABC";
        UpiQr qr = UpiQr.parse(payload);
        assertEquals(0, qr.paise());
        assertEquals(payload, qr.handoffPayload(0, "new-ref"));
    }

    @Test public void acceptsIssuerIndependentAddressesAndNormalizesUnsignedLinks() {
        UpiQr phonepe = UpiQr.parse("UPI://PAY/?pa=demo@ybl&pn=Demo Merchant&cu=INR&tag=a&tag=b");
        assertEquals("demo@ybl", phonepe.address());
        assertEquals("Demo Merchant", phonepe.name());
        assertEquals("upi://pay?pa=demo@ybl&pn=Demo%20Merchant&tag=a&tag=b&tr=new-ref&am=100.00&cu=INR",
                phonepe.handoffPayload(10_000, "new-ref"));
        UpiQr bank = UpiQr.parse("upi://pay?pa=sample@federal&pn=Demo%20Shop&am=261.80&cu=INR&am=261.80");
        assertEquals("sample@federal", bank.address());
        assertEquals(26_180, bank.paise());
    }

    @Test public void keepsTheOriginalQrAndItsReferenceSeparateFromThePaymentLink() {
        String original = "UPI://PAY/?PA=demo@ybl&PN=Demo Merchant&TR=invoice123&AM=0&CU=INR";
        UpiQr qr = UpiQr.parse(original);
        assertEquals(original, qr.payload());
        assertEquals("upi://pay?pa=demo@ybl&pn=Demo%20Merchant&tr=invoice123&am=11.00&cu=INR",
                qr.handoffPayload(1100, "new-ref"));
    }

    @Test public void recognizesExplicitProviderDeclinesWithoutGuessingFromMissingData() {
        assertTrue(Upi.reportsDecline("txnId=SYNTHETIC&Status=FAILURE&responseCode=U99"));
        assertTrue(Upi.reportsDecline("status=declined"));
        assertFalse(Upi.reportsDecline("Status=SUBMITTED"));
        assertFalse(Upi.reportsDecline("Status=SUCCESS"));
        assertFalse(Upi.reportsDecline(null));
    }

    @Test public void rejectsNonPaymentAndAmbiguousQrCodes() {
        for (String payload : new String[]{"https://example.com", "000201010211", "upi://mandate?pa=shop@bank",
                "upi://pay?pa=9988776655", "upi://pay?pa=one@bank&pa=two@bank",
                "upi://pay?pa=shop@bank&am=-1", "upi://pay?pa=shop@bank&cu=USD",
                "upi://pay?pa=shop@bank&am=1&am=10"}) {
            assertThrows(IllegalArgumentException.class, () -> UpiQr.parse(payload));
        }
    }
}
