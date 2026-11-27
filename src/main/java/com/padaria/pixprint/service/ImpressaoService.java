package com.padaria.pixprint.service;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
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

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    public synchronized void imprimirFichaPao(Pedido pedido) {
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

            LocalDateTime dataPagamento = pedido.getPagoEm() != null ? pedido.getPagoEm() : LocalDateTime.now();
            String dataHora = dataPagamento.format(FORMATTER);

            String txid = pedido.getTxid();
            String fichaCurta = (txid != null && txid.length() > 8)
                ? txid.substring(txid.length() - 8)
                : txid;

            escpos.writeLF(titulo, "PADARIA KI-PAO")
                .writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, "VALE PAO - PAGO VIA PIX")
                .writeLF(valorDestaque, valorFormat)
                .writeLF(negritoCentro, "Ficha: #" + fichaCurta)
                .writeLF(centro, "Pago em: " + dataHora)
                .writeLF(centro, "TxID: " + txid)
                .writeLF(centro, "------------------------------")
                .writeLF(negritoCentro, "ENTREGUE NO BALCAO");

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