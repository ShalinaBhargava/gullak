package app.kidhargaya.ledger;

import org.junit.Test;

import static org.junit.Assert.*;

public class MoneyTest {
    @Test public void paiseRemainExactAcrossParsingAndDisplay() {
        assertEquals(10_000_025, Money.parse("1,00,000.25"));
        assertEquals(10_000_025, Money.parse("100,000.25"));
        assertEquals("100000.25", Money.decimal(10_000_025));
        assertEquals("₹1,00,000.25", Money.display(10_000_025));
        assertEquals("₹0", Money.display(0));
        assertEquals("₹0.01", Money.display(1));
    }

    @Test public void rejectsInvalidAndUnrepresentableInputs() {
        for (String input : new String[]{"-10", "0", "12.345", "1e3", "10,00", "1,00,00,00,000"}) {
            assertThrows(input, IllegalArgumentException.class, () -> Money.parse(input));
        }
    }
}
