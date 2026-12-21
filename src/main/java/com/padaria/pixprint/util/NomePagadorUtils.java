package com.padaria.pixprint.util;

import java.util.Locale;
import java.util.Set;

public final class NomePagadorUtils {

    private static final Locale LOCALE_PT_BR = Locale.of("pt", "BR");
    private static final Set<String> CONECTORES = Set.of("da", "de", "do", "das", "dos", "e");
    private static final int TAMANHO_MAXIMO = 120;

    private NomePagadorUtils() {
    }

    public static String abreviar(String nomeCompleto) {
        if (nomeCompleto == null) {
            return null;
        }

        String limpo = nomeCompleto
                .replaceAll("[\\x00-\\x1F\\x7F]", " ")
                .replaceAll("\\s+", " ")
                .trim();

        if (limpo.isEmpty()) {
            return null;
        }

        String[] partes = limpo.split(" ");
        String primeiro = partes[0];
        String ultimoValido = null;

        for (int i = partes.length - 1; i >= 1; i--) {
            String parte = partes[i];
            if (!parte.isEmpty() && !CONECTORES.contains(parte.toLowerCase(LOCALE_PT_BR))) {
                ultimoValido = parte;
                break;
            }
        }

        String resultado = (ultimoValido != null)
                ? primeiro + " " + ultimoValido.charAt(0) + "."
                : primeiro;

        resultado = resultado.toUpperCase(LOCALE_PT_BR);
        return resultado.length() > TAMANHO_MAXIMO
                ? resultado.substring(0, TAMANHO_MAXIMO)
                : resultado;
    }
}