package com.padaria.pixprint.util;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class NomePagadorUtilsTest {

    @Test
    void ignoraConectoresEAbreviaUltimoSobrenome() {
        assertEquals("MARIA S.", NomePagadorUtils.abreviar("Maria da Silva e Souza"));
        assertEquals("JOÃO O.", NomePagadorUtils.abreviar("  João\tde  Oliveira  "));
    }

    @Test
    void trataNomeUnicoENuloOuEmBranco() {
        assertEquals("PEDRO", NomePagadorUtils.abreviar("Pedro"));
        assertNull(NomePagadorUtils.abreviar(null));
        assertNull(NomePagadorUtils.abreviar("   \n\t "));
    }
}