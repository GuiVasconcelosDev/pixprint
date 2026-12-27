package com.padaria.pixprint.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.CancelarPedidoRequest;
import com.padaria.pixprint.dto.FechamentoCaixaResponse;
import com.padaria.pixprint.dto.FilaCaixaResponse;
import com.padaria.pixprint.dto.ItemCaixaResponse;
import com.padaria.pixprint.dto.PainelResponse;
import com.padaria.pixprint.dto.VendaDinheiroRequest;
import com.padaria.pixprint.model.Pedido;
import com.padaria.pixprint.model.StatusPedido;
import com.padaria.pixprint.repository.PedidoRepository;
import com.padaria.pixprint.service.ImpressaoService;
import com.padaria.pixprint.service.PainelService;
import com.padaria.pixprint.service.PedidoService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/caixa")
public class CaixaController {

    private static final Logger log = LoggerFactory.getLogger(CaixaController.class);
    private static final Pattern TXID = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");
    private static final long MINUTOS_IMPRESSAO_TRAVADA = 2L;

    private final PedidoRepository repository;
    private final PedidoService pedidoService;
    private final PainelService painelService;
    private final ImpressaoService impressaoService;
    private final CaixaAuthController authController;
    private final AuditoriaService auditoria;

    @Value("${padaria.fuso:America/Fortaleza}")
    private String fusoPadaria = "America/Fortaleza";

    public CaixaController(
            PedidoRepository repository,
            ImpressaoService impressaoService,
            CaixaAuthController authController,
            PedidoService pedidoService,
            PainelService painelService,
            AuditoriaService auditoria) {
        this.repository = repository;
        this.impressaoService = impressaoService;
        this.authController = authController;
        this.pedidoService = pedidoService;
        this.painelService = painelService;
        this.auditoria = auditoria;
    }

    private void validarTxid(String txid) {
        if (txid == null || !TXID.matcher(txid).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador inválido.");
        }
    }

    @PostMapping("/reimprimir/{txid}")
    public ResponseEntity<?> reimprimirFicha(
            @PathVariable String txid,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {

        validarTxid(txid);
        Pedido pedido = repository.findByTxid(txid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido não encontrado."));

        if (pedido.getStatus() == StatusPedido.PENDENTE) {
            return ResponseEntity.badRequest()
                    .body(Map.of("erro", "Não é possível imprimir uma ficha ainda não paga."));
        }
        if (pedido.getStatus() == StatusPedido.RETIRADA) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Esta ficha já foi retirada no balcão e não pode ser reimpressa."));
        }
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Esta ficha foi cancelada e não pode ser reimpressa."));
        }

        OffsetDateTime agora = OffsetDateTime.now();
        int reservado;
        if (pedido.getStatus() == StatusPedido.IMPRIMINDO) {
            reservado = repository.reassumirImpressaoTravada(
                    pedido.getId(), agora.minusMinutes(MINUTOS_IMPRESSAO_TRAVADA), agora);
        } else {
            reservado = repository.reservarParaImpressao(
                    pedido.getId(),
                    List.of(StatusPedido.PAGO, StatusPedido.IMPRESSO, StatusPedido.ERRO_IMPRESSAO),
                    agora);
        }

        if (reservado == 0) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Esta ficha já está em impressão ou foi alterada por outro operador."));
        }

        Pedido atualizado = repository.findById(pedido.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido não encontrado."));

        String operador = authController.getUsuarioDaSessao(token);
        String operadorSeguro = operador != null ? operador : "desconhecido";

        try {
            impressaoService.imprimirFichaPao(atualizado, true);
        } catch (Exception e) {
            repository.marcarErroImpressao(atualizado.getId());
            log.error("Falha ao reimprimir a ficha {}: {}", atualizado.getCodigoFicha(), e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("erro", "Falha ao imprimir. Verifique a impressora."));
        }

        repository.concluirReimpressao(atualizado.getId(), OffsetDateTime.now(), operadorSeguro);
        auditoria.registrar(operadorSeguro, "REIMPRESSAO", atualizado.getCodigoFicha(),
                "valor " + atualizado.getValor(), request.getRemoteAddr());
        return ResponseEntity.ok(Map.of("mensagem", "2ª via reimpressa com sucesso."));
    }

    @PostMapping("/retirar/{txid}")
    public ResponseEntity<?> marcarRetirada(
            @PathVariable String txid,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {

        validarTxid(txid);
        Pedido pedido = repository.findByTxid(txid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido não encontrado."));

        if (pedido.getStatus() == StatusPedido.PENDENTE) {
            return ResponseEntity.badRequest()
                    .body(Map.of("erro", "Não é possível dar baixa em pedido não pago."));
        }
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Esta ficha foi cancelada."));
        }
        if (pedido.getStatus() == StatusPedido.RETIRADA) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha já baixada anteriormente."));
        }

        pedido.setStatus(StatusPedido.RETIRADA);
        pedido.setRetiradoEm(OffsetDateTime.now());
        pedido.setImpressaoIniciadaEm(null);

        try {
            repository.save(pedido);
        } catch (OptimisticLockingFailureException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha já baixada ou alterada por outro operador."));
        }

        String operador = authController.getUsuarioDaSessao(token);
        String operadorSeguro = operador != null ? operador : "desconhecido";
        auditoria.registrar(operadorSeguro, "BAIXA", pedido.getCodigoFicha(),
                "valor " + pedido.getValor(), request.getRemoteAddr());

        return ResponseEntity.ok(Map.of("mensagem", "Retirada confirmada."));
    }

    @PostMapping("/cancelar/{txid}")
    public ResponseEntity<?> cancelarPedido(
            @PathVariable String txid,
            @RequestBody @Valid CancelarPedidoRequest body,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {

        validarTxid(txid);
        Pedido pedido = repository.findByTxid(txid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido não encontrado."));

        if (pedido.getStatus() == StatusPedido.RETIRADA) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Não é possível cancelar uma ficha já retirada."));
        }
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha já está cancelada."));
        }
        if (pedido.getStatus() == StatusPedido.IMPRIMINDO) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha está em impressão no momento. Aguarde antes de cancelar."));
        }

        String operador = authController.getUsuarioDaSessao(token);
        String operadorSeguro = operador != null ? operador : "desconhecido";
        String motivoLimpo = AuditoriaService.limpar(body.motivo().trim(), 255);

        pedido.setStatus(StatusPedido.CANCELADO);
        pedido.setCanceladoEm(OffsetDateTime.now());
        pedido.setCanceladoPor(operadorSeguro);
        pedido.setMotivoCancelamento(motivoLimpo);

        try {
            repository.save(pedido);
        } catch (OptimisticLockingFailureException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Este pedido foi alterado por outro operador. Atualize a tela."));
        }

        auditoria.registrar(operadorSeguro, "CANCELAMENTO", pedido.getCodigoFicha(),
                "valor " + pedido.getValor() + " motivo=" + motivoLimpo, request.getRemoteAddr());
        return ResponseEntity.ok(Map.of("mensagem", "Ficha cancelada com sucesso."));
    }

    @GetMapping("/fechamento")
    public ResponseEntity<FechamentoCaixaResponse> fecharCaixa(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {

        ZoneId fuso = ZoneId.of(fusoPadaria);
        LocalDate diaConsulta = (data != null) ? data : LocalDate.now(fuso);
        OffsetDateTime inicioDia = diaConsulta.atStartOfDay(fuso).toOffsetDateTime();
        OffsetDateTime fimExclusivo = diaConsulta.plusDays(1).atStartOfDay(fuso).toOffsetDateTime();

        List<Pedido> pedidosPagos = repository
                .findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
                        StatusPedido.STATUS_PAGOS, inicioDia, fimExclusivo);

        BigDecimal totalVendido = pedidosPagos.stream()
                .map(Pedido::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ItemCaixaResponse> itens = pedidosPagos.stream()
                .map(p -> new ItemCaixaResponse(
                        p.getId(),
                        p.getTxid(),
                        p.getCodigoFicha(),
                        p.getFormaPagamento(),
                        p.getValor(),
                        p.getStatus(),
                        p.getPagoEm(),
                        p.getImpressoEm()))
                .toList();

        return ResponseEntity.ok(new FechamentoCaixaResponse(
                diaConsulta,
                itens.size(),
                totalVendido,
                itens));
    }

    @PostMapping("/dinheiro")
    public ResponseEntity<?> registrarVendaDinheiro(
            @RequestBody VendaDinheiroRequest requisicao,
            @RequestHeader("X-Caixa-Token") String token,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        try {
            var resultado = pedidoService.registrarVendaDinheiroComIdempotencia(
                    requisicao == null ? null : requisicao.valor(),
                    idempotencyKey);
            Pedido pedido = resultado.pedido();

            if (!resultado.reutilizada()) {
                String operador = authController.getUsuarioDaSessao(token);
                String operadorSeguro = operador != null ? operador : "desconhecido";
                auditoria.registrar(operadorSeguro, "VENDA_DINHEIRO", pedido.getCodigoFicha(),
                        "valor " + pedido.getValor(), request.getRemoteAddr());
            }

            HttpStatus statusHttp = resultado.reutilizada() ? HttpStatus.OK : HttpStatus.CREATED;
            return ResponseEntity.status(statusHttp).body(Map.of(
                    "txid", pedido.getTxid(),
                    "codigoFicha", pedido.getCodigoFicha(),
                    "status", pedido.getStatus().name(),
                    "duplicada", resultado.reutilizada()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("erro", e.getMessage()));
        }
    }

    @GetMapping("/painel")
    public ResponseEntity<PainelResponse> painel(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
        LocalDate dia = (data != null) ? data : LocalDate.now(ZoneId.of(fusoPadaria));
        return ResponseEntity.ok(painelService.gerar(dia));
    }

    @GetMapping("/fila")
    public ResponseEntity<FilaCaixaResponse> fila() {
        ZoneId fuso = ZoneId.of(fusoPadaria);
        LocalDate hoje = LocalDate.now(fuso);
        OffsetDateTime inicio = hoje.atStartOfDay(fuso).toOffsetDateTime();
        OffsetDateTime fimExclusivo = hoje.plusDays(1).atStartOfDay(fuso).toOffsetDateTime();

        List<StatusPedido> abertos = List.of(
                StatusPedido.PAGO,
                StatusPedido.IMPRIMINDO,
                StatusPedido.IMPRESSO,
                StatusPedido.ERRO_IMPRESSAO);

        List<Pedido> pedidos = repository
                .findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
                        abertos, inicio, fimExclusivo);

        long errosImpressao = repository.countByStatusAndPagoEmGreaterThanEqualAndPagoEmLessThan(
                StatusPedido.ERRO_IMPRESSAO, inicio, fimExclusivo);
        long travadosImpressao = repository
                .countByStatusAndImpressaoIniciadaEmLessThanAndPagoEmGreaterThanEqualAndPagoEmLessThan(
                        StatusPedido.IMPRIMINDO,
                        OffsetDateTime.now().minusMinutes(MINUTOS_IMPRESSAO_TRAVADA),
                        inicio,
                        fimExclusivo);

        List<FilaCaixaResponse.ItemFila> itens = pedidos.stream()
                .map(p -> new FilaCaixaResponse.ItemFila(
                        p.getTxid(),
                        p.getCodigoFicha(),
                        p.getValor(),
                        p.getFormaPagamento(),
                        p.getStatus(),
                        p.getNomePagador(),
                        p.getPagoEm(),
                        p.getImpressoEm()))
                .toList();

        return ResponseEntity.ok(new FilaCaixaResponse(hoje, errosImpressao, travadosImpressao, itens));
    }
}