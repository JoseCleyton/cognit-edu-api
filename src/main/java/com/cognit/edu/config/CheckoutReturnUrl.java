package com.cognit.edu.config;

import java.net.URI;
import java.util.Locale;

public record CheckoutReturnUrl(String callback, String origin, boolean secure) {

    public static CheckoutReturnUrl from(String baseUrl) {
        URI uri = URI.create(baseUrl);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if ((!scheme.equals("http") && !scheme.equals("https")) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid mercado-pago.return-base-url");
        }
        String base = baseUrl.replaceAll("/+$", "");
        return new CheckoutReturnUrl(base + "/pagamento/retorno",
                scheme + "://" + uri.getRawAuthority(), scheme.equals("https"));
    }
}
