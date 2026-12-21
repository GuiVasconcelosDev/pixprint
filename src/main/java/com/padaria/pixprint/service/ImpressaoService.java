package com.padaria.pixprint.service;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import javax.print.PrintService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.github.anastaciocintra.escpos.EscPos;
import com.github.anastaciocintra.escpos.EscPosConst;
import com.github.anastaciocintra.escpos.Style;
import com.github.anastaciocintra.output.PrinterOutputStream;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;

@Service
public class ImpressaoService {

    private static final ZoneId FUSO_PADARIA = ZoneId.of("America/Fortaleza");
    private static final Locale LOCALE_PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final long TIMEOUT_LOCK_SEGUNDOS = 10L;

    private final ReentrantLock lockImpressora = new ReentrantLock(true);

    @Value("${impressora.porta:/dev/usb/lp0}")
    private String portaImpressora;

    @Value("${padaria.nome:PADARIA KI-PAO}")
    private String nomePadaria;

    @Value("${impressora.feed-corte:1}")
    private int linhasAvancoCorte;

    public void imprimirFichaPao(Pedido pedido) {
        imprimirFichaPao(pedido, false);
    }

    public void imprimirFichaPao(Pedido pedido, boolean segundaVia) {
        boolean adquirido;
        try {
            adquirido = lockImpressora.tryLock(TIMEOUT_LOCK_SEGUNDOS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Impressão interrompida ao aguardar a impressora.", e);
        }

        if (!adquirido) {
            throw new RuntimeException("Impressora ocupada ou sem resposta.");
        }

        try (OutputStream outputStream = abrirOutputStream();
             EscPos escpos = new EscPos(outputStream)) {

            // ESC @ reseta estados residuais de impressões interrompidas
            escpos.write(0x1B).write(0x40);
            escpos.setCharacterCodeTable(EscPos.CharacterCodeTable.CP860_Portuguese);
            escpos.write(0x1B).write(0x33).write(22);

            Style titulo = new Style()
                .setFontSize(Style.FontSize._2, Style.FontSize._2)
                .setJustification(EscPosConst.Justification.Center)
                .setBold(true);

            Style valorDestaque = new Style()
                .setFontSize(Style.FontSize._3, Style.FontSize._3)
                .setJustification(EscPosConst.Justification.Center)
                .setBold(true);

            Style centro = new Style()
                .setJustification(EscPosConst.Justification.Center);

            Style negritoCentro = new Style()
                .setJustification(EscPosConst.Justification.Center)
                .setBold(true);

            String valorFormat = pedido.getValor() != null
                ? String.format(LOCALE_PT_BR, "R$ %,.2f", pedido.getValor())
                : "R$ 0,00";

            OffsetDateTime dataUtc = pedido.getPagoEm() != null ? pedido.getPagoEm() : OffsetDateTime.now();
            String dataHora = dataUtc.atZoneSameInstant(FUSO_PADARIA).format(FORMATTER);

            String tipoPagamento = pedido.getFormaPagamento() == FormaPagamento.DINHEIRO
                ? "VALE PAO - PAGO EM DINHEIRO"
                : "VALE PAO - PAGO VIA PIX";

            String nomeSeguro = limparTextoImpressao(nomePadaria).toUpperCase(LOCALE_PT_BR);
            String referencia = limparTextoImpressao(pedido.getReferencia());
            String fichaCurta = limparTextoImpressao(pedido.getCodigoFicha());
            String pagador = limparTextoImpressao(pedido.getNomePagador());

            escpos.writeLF(titulo, nomeSeguro);

            if (segundaVia) {
                escpos.writeLF(negritoCentro, "*** 2a VIA (REIMPRESSAO) ***");
            }

            escpos.writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, tipoPagamento)
                .writeLF(valorDestaque, valorFormat)
                .writeLF(negritoCentro, "Ficha: #" + fichaCurta);

            if (!pagador.isEmpty()) {
                escpos.writeLF(centro, "Pagador: " + pagador);
            }

            escpos.writeLF(centro, "Pago em: " + dataHora)
                .writeLF(centro, "ID: " + referencia)
                .writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, "ENTREGUE NO BALCAO");

            escpos.feed(Math.clamp(linhasAvancoCorte, 0, 20));
            escpos.write(0x1D).write(0x56).write(0x42).write(0x01);

        } catch (Exception e) {
            throw new RuntimeException("Falha física na impressora: " + e.getMessage(), e);
        } finally {
            lockImpressora.unlock();
        }
    }

    private static String limparTextoImpressao(String texto) {
        if (texto == null) return "";
        return texto.replaceAll("[\\x00-\\x1F\\x7F]", "").trim();
    }

    private OutputStream abrirOutputStream() throws Exception {
        boolean isWindows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");

        if (isWindows && !portaImpressora.startsWith("\\\\")) {
            PrintService printService = PrinterOutputStream.getPrintServiceByName(portaImpressora);
            if (printService == null) {
                throw new IllegalStateException("Impressora não encontrada no Windows: " + portaImpressora);
            }
            return new PrinterOutputStream(printService);
        }

        return new FileOutputStream(portaImpressora);
    }
}