package com.padaria.pixprint.service;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.Charset;

import org.junit.jupiter.api.Test;

class ImpressaoServiceTest {

    private static final Charset CP860 = Charset.forName("IBM860");

    @Test
    void preservaAcentosPortuguesesEmCp860ERemoveControleEEmojis() {
        String bruto = "JOÃO\u001B[31m CLÁUDIA\r\nCONCEIÇÃO ☕\u0085 JOSÉ";

        String limpo = ImpressaoService.limparTextoImpressao(bruto, CP860);

        assertEquals("JOÃO [31m CLÁUDIA CONCEIÇÃO JOSÉ", limpo);
    }

    @Test
    void truncaTextoMaiorQueLargura58mm() {
        String longo = "NOME MUITO GRANDE QUE PASSA DE TRINTA E DUAS COLUNAS";
        String truncado = ImpressaoService.truncar(longo, 32);

        assertEquals(32, truncado.length());
    }
}