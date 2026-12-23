package com.padaria.pixprint.service;

import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.print.PrintService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.github.anastaciocintra.escpos.EscPos;
import com.github.anastaciocintra.escpos.EscPosConst;
import com.github.anastaciocintra.escpos.Style;
import com.github.anastaciocintra.output.PrinterOutputStream;
import com.padaria.pixprint.model.FormaPagamento;
import com.padaria.pixprint.model.Pedido;

import jakarta.annotation.PreDestroy;

@Service
public class ImpressaoService {

    private static final Locale LOCALE_PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final long TIMEOUT_LOCK_SEGUNDOS = 5L;

    private final Semaphore semaforoImpressora = new Semaphore(1, true);
    private final ExecutorService executorImpressao = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "impressora-escpos");
        t.setDaemon(true);
        return t;
    });

    @Value("${impressora.porta:/dev/usb/lp0}")
    private String portaImpressora = "/dev/usb/lp0";

    @Value("${padaria.nome:PADARIA KI-PAO}")
    private String nomePadaria = "PADARIA KI-PAO";

    @Value("${padaria.fuso:America/Fortaleza}")
    private String fusoPadaria = "America/Fortaleza";

    @Value("${impressora.largura-colunas:32}")
    private int larguraColunas = 32;

    @Value("${impressora.charset:IBM860}")
    private String charsetImpressora = "IBM860";

    @Value("${impressora.tem-guilhotina:false}")
    private boolean temGuilhotina = false;

    @Value("${impressora.feed-corte:3}")
    private int linhasAvancoCorte = 3;

    @Value("${impressora.timeout-segundos:15}")
    private long timeoutEscritaSegundos = 15L;

    @PreDestroy
    public void encerrarExecutor() {
        executorImpressao.shutdownNow();
    }

    public void imprimirFichaPao(Pedido pedido) {
        imprimirFichaPao(pedido, false);
    }

    public void imprimirFichaPao(Pedido pedido, boolean segundaVia) {
        boolean adquirido;
        try {
            adquirido = semaforoImpressora.tryAcquire(TIMEOUT_LOCK_SEGUNDOS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Impressão interrompida ao aguardar a impressora.", e);
        }

        if (!adquirido) {
            throw new RuntimeException("Impressora ocupada ou sem resposta.");
        }

        Future<?> tarefa;
        try {
            tarefa = executorImpressao.submit(() -> {
                try {
                    executarImpressaoFisica(pedido, segundaVia);
                } finally {
                    semaforoImpressora.release();
                }
            });
        } catch (RuntimeException e) {
            semaforoImpressora.release();
            throw e;
        }

        try {
            tarefa.get(Math.max(timeoutEscritaSegundos, 1), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new RuntimeException("Impressora sem resposta (tempo esgotado).", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Impressão interrompida.", e);
        } catch (ExecutionException e) {
            Throwable causa = e.getCause() != null ? e.getCause() : e;
            if (causa instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException("Falha física na impressora: " + causa.getMessage(), causa);
        }
    }

    private void executarImpressaoFisica(Pedido pedido, boolean segundaVia) {
        int colunas = Math.clamp(larguraColunas, 24, 48);
        int colunasDupla = colunas / 2;
        Charset charset = resolverCharset();
        ZoneId fuso = ZoneId.of(fusoPadaria);
        String separador = "-".repeat(colunas);

        try (OutputStream outputStream = abrirOutputStream();
             EscPos escpos = new EscPos(outputStream)) {

            // ESC @ reseta estados residuais de impressões interrompidas
            escpos.write(0x1B).write(0x40);
            escpos.setCharacterCodeTable(EscPos.CharacterCodeTable.CP860_Portuguese);
            escpos.setCharsetName(charset.name());
            // 28 dots de espaçamento evita cortar acentos maiúsculos em Fonte A (24 dots)
            escpos.write(0x1B).write(0x33).write(28);

            Style dupla = new Style()
                    .setFontSize(Style.FontSize._2, Style.FontSize._2)
                    .setJustification(EscPosConst.Justification.Center)
                    .setBold(true);

            Style alturaDupla = new Style()
                    .setFontSize(Style.FontSize._1, Style.FontSize._2)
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
            String dataHora = dataUtc.atZoneSameInstant(fuso).format(FORMATTER);

            String tipoPagamento = pedido.getFormaPagamento() == FormaPagamento.DINHEIRO
                    ? "VALE PAO - PAGO EM DINHEIRO"
                    : "VALE PAO - PAGO VIA PIX";

            String nomeSeguro = limparTextoImpressao(nomePadaria, charset).toUpperCase(LOCALE_PT_BR);
            String referencia = limparTextoImpressao(pedido.getReferencia(), charset);
            String fichaCurta = limparTextoImpressao(pedido.getCodigoFicha(), charset);
            String pagador = limparTextoImpressao(pedido.getNomePagador(), charset);

            Style estiloTitulo = nomeSeguro.length() <= colunasDupla ? dupla : alturaDupla;
            Style estiloValor = valorFormat.length() <= colunasDupla ? dupla : alturaDupla;

            escpos.writeLF(estiloTitulo, nomeSeguro);

            if (segundaVia) {
                escpos.writeLF(negritoCentro, "*** 2a VIA (REIMPRESSAO) ***");
            }

            escpos.writeLF(centro, separador)
                    .writeLF(negritoCentro, tipoPagamento)
                    .writeLF(estiloValor, valorFormat)
                    .writeLF(negritoCentro, "Ficha: #" + fichaCurta);

            if (!pagador.isEmpty()) {
                String linhaPagador = "Pagador: " + pagador;
                if (linhaPagador.length() <= colunas) {
                    escpos.writeLF(centro, linhaPagador);
                } else {
                    escpos.writeLF(centro, "Pagador:")
                            .writeLF(centro, truncar(pagador, colunas));
                }
            }

            escpos.writeLF(centro, "Pago em: " + dataHora);

            // endToEndId do Pix tem 32 chars: imprimir em linha própria evita quebra em 58mm
            if (!referencia.isEmpty()) {
                escpos.writeLF(centro, "ID:");
                for (int i = 0; i < referencia.length(); i += colunas) {
                    escpos.writeLF(centro, referencia.substring(i, Math.min(i + colunas, referencia.length())));
                }
            }

            escpos.writeLF(centro, separador)
                    .writeLF(negritoCentro, "ENTREGUE NO BALCAO");

            escpos.feed(Math.clamp(linhasAvancoCorte, 0, 20));
            if (temGuilhotina) {
                escpos.write(0x1D).write(0x56).write(0x42).write(0x01);
            }

        } catch (Exception e) {
            throw new RuntimeException("Falha física na impressora: " + e.getMessage(), e);
        }
    }

    Charset resolverCharset() {
        if (charsetImpressora != null && !charsetImpressora.isBlank() && Charset.isSupported(charsetImpressora)) {
            return Charset.forName(charsetImpressora);
        }
        return Charset.forName("IBM860");
    }

    static String limparTextoImpressao(String texto, Charset charset) {
        if (texto == null) return "";
        String semControle = texto.replaceAll("[\\x00-\\x1F\\x7F-\\x9F]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        CharsetEncoder encoder = charset.newEncoder();
        StringBuilder sb = new StringBuilder(semControle.length());
        for (int i = 0; i < semControle.length(); ) {
            int cp = semControle.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            if (encoder.canEncode(ch)) {
                sb.append(ch);
            }
            i += Character.charCount(cp);
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    static String truncar(String texto, int maxColunas) {
        if (texto == null) return "";
        return texto.length() <= maxColunas ? texto : texto.substring(0, maxColunas);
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