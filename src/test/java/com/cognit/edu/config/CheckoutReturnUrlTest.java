package com.cognit.edu.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CheckoutReturnUrlTest {
    @Test
    void derivesCallbackAndOriginFromBasePath() {
        var url = CheckoutReturnUrl.from("https://example.com:8443/app/");
        assertEquals("https://example.com:8443/app/pagamento/retorno", url.callback());
        assertEquals("https://example.com:8443", url.origin());
    }

    @Test
    void rejectsUrlsThatCannotSafelyBeUsedAsBase() {
        for (String url : new String[] {"", "ftp://example.com", "https://user@example.com",
                "https://example.com?next=1", "https://example.com#fragment"}) {
            assertThrows(IllegalArgumentException.class, () -> CheckoutReturnUrl.from(url));
        }
    }
}
