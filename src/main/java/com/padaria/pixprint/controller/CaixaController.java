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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.padaria.pixprint.audit.AuditoriaService;
import com.padaria.pixprint.dto.FechamentoCaixaResponse;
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

@RestController
@RequestMapping("/api/caixa")
public class CaixaController {

    private static final Logger log = LoggerFactory.getLogger(CaixaController.class);
    private static final ZoneId FUSO_PADARIA = ZoneId.of("America/Fortaleza");
    private static final Pattern TXID = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");

    private final PedidoRepository repository;
    private final PedidoService pedidoService;
    private final PainelService painelService;
    private final ImpressaoService impressaoService;
    private final CaixaAuthController authController;
    private final AuditoriaService auditoria;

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

        String operador = authController.getUsuarioDaSessao(token);
        OffsetDateTime agora = OffsetDateTime.now();

        boolean impresso;
        try {
            impressaoService.imprimirFichaPao(pedido, true);
            impresso = true;
        } catch (Exception e) {
            log.error("Falha ao reimprimir a ficha {}: {}", pedido.getCodigoFicha(), e.getMessage());
            impresso = false;
        }

        if (impresso) {
            pedido.setStatus(StatusPedido.IMPRESSO);
            if (pedido.getImpressoEm() == null) {
                pedido.setImpressoEm(agora);
            }
            pedido.setReimpressoEm(agora);
            pedido.setReimpressoPor(operador != null ? operador : "desconhecido");
        } else {
            pedido.setStatus(StatusPedido.ERRO_IMPRESSAO);
        }

        try {
            repository.save(pedido);
        } catch (OptimisticLockingFailureException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Este pedido foi alterado simultaneamente por outro operador. Atualize a tela."));
        }

        if (!impresso) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("erro", "Falha ao imprimir. Verifique a impressora."));
        }

        auditoria.registrar(operador, "REIMPRESSAO", pedido.getCodigoFicha(),
                "valor " + pedido.getValor(), request.getRemoteAddr());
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

        if (pedido.getStatus() == StatusPedido.RETIRADA) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha já baixada anteriormente."));
        }

        pedido.setStatus(StatusPedido.RETIRADA);
        pedido.setRetiradoEm(OffsetDateTime.now());

        try {
            repository.save(pedido);
        } catch (OptimisticLockingFailureException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erro", "Ficha já baixada ou alterada por outro operador."));
        }

        auditoria.registrar(authController.getUsuarioDaSessao(token), "BAIXA", pedido.getCodigoFicha(),
                "valor " + pedido.getValor(), request.getRemoteAddr());

        return ResponseEntity.ok(Map.of("mensagem", "Retirada confirmada."));
    }

    @GetMapping("/fechamento")
    public ResponseEntity<FechamentoCaixaResponse> fecharCaixa(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {

        LocalDate diaConsulta = (data != null) ? data : LocalDate.now(FUSO_PADARIA);
        OffsetDateTime inicioDia = diaConsulta.atStartOfDay(FUSO_PADARIA).toOffsetDateTime();
        OffsetDateTime fimExclusivo = diaConsulta.plusDays(1).atStartOfDay(FUSO_PADARIA).toOffsetDateTime();

        List<StatusPedido> statuses = List.of(
                StatusPedido.PAGO,
                StatusPedido.IMPRESSO,
                StatusPedido.ERRO_IMPRESSAO,
                StatusPedido.RETIRADA
        );

        List<Pedido> pedidosPagos = repository
                .findByStatusInAndPagoEmGreaterThanEqualAndPagoEmLessThanOrderByPagoEmDesc(
                        statuses, inicioDia, fimExclusivo);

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
                        p.getImpressoEm()
                ))
                .toList();

        return ResponseEntity.ok(new FechamentoCaixaResponse(
                diaConsulta,
                itens.size(),
                totalVendido,
                itens
        ));
    }

    @PostMapping("/dinheiro")
    public ResponseEntity<?> registrarVendaDinheiro(
            @RequestBody VendaDinheiroRequest requisicao,
            @RequestHeader("X-Caixa-Token") String token,
            HttpServletRequest request) {
        try {
            Pedido pedido = pedidoService.registrarVendaDinheiro(requisicao == null ? null : requisicao.valor());
            auditoria.registrar(authController.getUsuarioDaSessao(token), "VENDA_DINHEIRO", pedido.getCodigoFicha(),
                    "valor " + pedido.getValor(), request.getRemoteAddr());
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "codigoFicha", pedido.getCodigoFicha(),
                    "status", pedido.getStatus().name()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("erro", e.getMessage()));
        }
    }

    @GetMapping("/painel")
    public ResponseEntity<PainelResponse> painel(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
        LocalDate dia = (data != null) ? data : LocalDate.now(FUSO_PADARIA);
        return ResponseEntity.ok(painelService.gerar(dia));
    }
}