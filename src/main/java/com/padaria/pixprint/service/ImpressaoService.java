package com.padaria.pixprint.service;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import javax.print.PrintService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.github.anastaciocintra.escpos.EscPos;
import com.github.anastaciocintra.escpos.EscPosConst;
import com.github.anastaciocintra.escpos.Style;
import com.github.anastaciocintra.output.PrinterOutputStream;
import com.padaria.pixprint.model.Pedido;

@Service
public class ImpressaoService {

    @Value("${impressora.porta:/dev/usb/lp0}")
    private String portaImpressora;

    @Value("${padaria.nome:PADARIA KI-PAO}")
    private String nomePadaria;

    @Value("${impressora.feed-corte:4}")
    private int linhasAvancoCorte;

    private static final ZoneId FUSO_PADARIA = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    public synchronized void imprimirFichaPao(Pedido pedido) {
        imprimirFichaPao(pedido, false);
    }

    public synchronized void imprimirFichaPao(Pedido pedido, boolean segundaVia) {
        try (OutputStream outputStream = abrirOutputStream();
             EscPos escpos = new EscPos(outputStream)) {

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

            String valorFormat = String.format(Locale.of("pt", "BR"), "R$ %.2f", pedido.getValor());

            OffsetDateTime dataUtc = pedido.getPagoEm() != null ? pedido.getPagoEm() : OffsetDateTime.now();
            String dataHora = dataUtc.atZoneSameInstant(FUSO_PADARIA).format(FORMATTER);

            String referencia = (pedido.getEndToEndId() != null && !pedido.getEndToEndId().isBlank())
                ? pedido.getEndToEndId()
                : pedido.getTxid();

            String fichaCurta = (referencia != null && referencia.length() > 8)
                ? referencia.substring(referencia.length() - 8)
                : referencia;

            escpos.writeLF(titulo, nomePadaria.toUpperCase());

            if (segundaVia) {
                escpos.writeLF(negritoCentro, "*** 2a VIA (REIMPRESSAO) ***");
            }

            escpos.writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, "VALE PAO - PAGO VIA PIX")
                .writeLF(valorDestaque, valorFormat)
                .writeLF(negritoCentro, "Ficha: #" + fichaCurta)
                .writeLF(centro, "Pago em: " + dataHora)
                .writeLF(centro, "ID: " + referencia)
                .writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, "ENTREGUE NO BALCAO");

            escpos.feed(linhasAvancoCorte);
            escpos.write(0x1D).write(0x56).write(0x42).write(0x01);

        } catch (Exception e) {
            throw new RuntimeException("Falha física na impressora: " + e.getMessage(), e);
        }
    }

    private OutputStream abrirOutputStream() throws Exception {
        boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");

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