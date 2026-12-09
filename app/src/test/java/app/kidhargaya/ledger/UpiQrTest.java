package app.kidhargaya.ledger;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class UpiQrTest {
    @Test public void signedDynamicQrPreservesFieldsAndPrefillsAmount() {
        String payload = "upi://pay?pa=shop%40bank&pn=Demo%20Shop&tr=abc123&am=261.80&cu=INR&sign=ABC%2B123";
        UpiQr qr = UpiQr.parse(payload);
        assertEquals("shop@bank", qr.address());
        assertEquals("Demo Shop", qr.name());
        assertEquals(26_180, qr.paise());
        assertEquals(payload, qr.handoffPayload(26_180));
    }

    @Test public void unsignedStaticQrCanFillAnAmountWithoutDroppingOtherFields() {
        UpiQr qr = UpiQr.parse("upi://pay?pa=shop%40bank&am=0.00&mc=1234&cu=INR");
        assertEquals("shop@bank", qr.name());
        assertEquals(0, qr.paise());
        assertEquals("upi://pay?pa=shop%40bank&mc=1234&cu=INR&am=10.10", qr.handoffPayload(1010));
    }

    @Test public void signedStaticQrRemainsUnchanged() {
        String payload = "upi://pay?pa=shop%40bank&pn=Demo&cu=INR&sign=ABC";
        assertEquals(payload, UpiQr.parse(payload).handoffPayload(26180));
    }

    @Test public void rejectsNonPaymentAndAmbiguousQrCodes() {
        for (String payload : new String[]{"https://example.com", "upi://mandate?pa=shop@bank",
                "upi://pay?pa=9988776655", "upi://pay?pa=one@bank&pa=two@bank",
                "upi://pay?pa=shop@bank&am=-1", "upi://pay?pa=shop@bank&cu=USD"}) {
            assertThrows(IllegalArgumentException.class, () -> UpiQr.parse(payload));
        }
    }
}
