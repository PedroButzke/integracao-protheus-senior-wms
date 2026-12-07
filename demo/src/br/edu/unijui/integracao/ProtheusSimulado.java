package br.edu.unijui.integracao;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Simula o TOTVS Protheus (local) com a parte que este plano customiza:
 *
 *  1. Tabela de OUTBOX (ZW1) gravada pelo ponto de entrada na mesma transação da OP.
 *  2. API REST (no Protheus real: TLPP no AppServer, em /rest/api/...) que:
 *     - lista as pendências da outbox                 GET  /rest/api/integracao/v1/pendencias
 *     - marca a pendência como enviada               POST /rest/api/integracao/v1/pendencias/{id}/enviado
 *     - recebe a confirmação de separação do WMS     POST /rest/api/integracao/v1/separacoes
 *       (no Protheus real: MsExecAuto da MATA261 - transferência para o armazém de processo)
 *
 * Os nomes de campo seguem o dicionário do Protheus (C2_NUM, D4_COD...) de propósito:
 * assim dá para ver o Tradutor convertendo para o modelo canônico.
 */
public class ProtheusSimulado {

    private static final String BASE = "/rest/api/integracao/v1";

    private final Map<String, RegistroOutbox> outboxZw1 = new ConcurrentHashMap<>();
    private final Map<String, String> transferenciasRealizadas = new ConcurrentHashMap<>();
    private final HttpServer servidor;

    public ProtheusSimulado(int porta) throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", porta), 0);
        servidor.createContext(BASE + "/pendencias", this::tratarPendencias);
        servidor.createContext(BASE + "/separacoes", this::tratarSeparacao);
    }

    public void iniciar() {
        servidor.start();
        Log.protheus("AppServer REST no ar em http://127.0.0.1:" + servidor.getAddress().getPort() + BASE);
    }

    public void parar() {
        servidor.stop(0);
    }

    /**
     * Simula o PCP liberando uma OP. No Protheus real, um ponto de entrada grava o registro na ZW1
     * DENTRO da mesma transação da OP (Transactional Outbox): ou grava os dois, ou nenhum.
     */
    public String liberarOrdemProducao(String numeroOp, String produtoAcabado, int quantidade, Map<String, Integer> empenhos) {
        String idEvento = UUID.randomUUID().toString();
        String itens = empenhos.entrySet().stream()
                .map(e -> "{\"D4_COD\":" + Json.texto(e.getKey()) + ",\"D4_QUANT\":" + e.getValue() + "}")
                .collect(Collectors.joining(","));
        String json = "{\"ZW1_ID\":" + Json.texto(idEvento)
                + ",\"ZW1_TIPO\":\"OP_LIBERADA\""
                + ",\"ZW1_FILIAL\":\"0101\""
                + ",\"C2_NUM\":" + Json.texto(numeroOp)
                + ",\"C2_PRODUTO\":" + Json.texto(produtoAcabado)
                + ",\"C2_QUANT\":" + quantidade
                + ",\"C2_LOCAL\":\"PR\""
                + ",\"empenhos\":[" + itens + "]}";
        outboxZw1.put(idEvento, new RegistroOutbox(idEvento, json, "PENDENTE"));
        Log.protheus("PCP liberou a OP " + numeroOp + " (" + quantidade + "x " + produtoAcabado + ")"
                + " -> ponto de entrada gravou evento OP_LIBERADA na outbox ZW1 (mesma transação)");
        return idEvento;
    }

    public boolean transferenciaRealizada(String numeroOp) {
        return transferenciasRealizadas.containsKey(numeroOp);
    }

    private void tratarPendencias(HttpExchange troca) throws IOException {
        if (!autenticado(troca)) {
            responder(troca, 401, "{\"erro\":\"nao autorizado\"}");
            return;
        }
        String caminho = troca.getRequestURI().getPath();
        if ("GET".equals(troca.getRequestMethod())) {
            String pendentes = outboxZw1.values().stream()
                    .filter(r -> r.status().equals("PENDENTE"))
                    .map(RegistroOutbox::json)
                    .collect(Collectors.joining(",", "[", "]"));
            responder(troca, 200, pendentes);
            return;
        }
        if ("POST".equals(troca.getRequestMethod()) && caminho.endsWith("/enviado")) {
            String id = caminho.replace(BASE + "/pendencias/", "").replace("/enviado", "");
            RegistroOutbox registro = outboxZw1.get(id);
            if (registro != null) {
                outboxZw1.put(id, new RegistroOutbox(id, registro.json(), "ENVIADO"));
            }
            responder(troca, 204, "");
            return;
        }
        responder(troca, 405, "{\"erro\":\"metodo nao suportado\"}");
    }

    private void tratarSeparacao(HttpExchange troca) throws IOException {
        if (!autenticado(troca)) {
            responder(troca, 401, "{\"erro\":\"nao autorizado\"}");
            return;
        }
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String numeroOp = Json.campo(corpo, "numeroOp");
        Map<String, String> resumo = new LinkedHashMap<>();
        resumo.put("OP", numeroOp);
        resumo.put("itens", String.valueOf(Json.objetosDoArray(corpo, "itens").size()));
        transferenciasRealizadas.put(numeroOp, corpo);
        Log.protheus("recebida separação concluída da OP " + numeroOp
                + " -> MsExecAuto(MATA261): transferência CD -> armazém PR de " + resumo.get("itens") + " item(ns). OP liberada para produzir!");
        responder(troca, 201, "{\"status\":\"transferencia gravada\",\"numeroOp\":" + Json.texto(numeroOp) + "}");
    }

    private boolean autenticado(HttpExchange troca) {
        String autorizacao = troca.getRequestHeaders().getFirst("Authorization");
        return autorizacao != null && autorizacao.startsWith("Basic ");
    }

    private static void responder(HttpExchange troca, int status, String corpo) throws IOException {
        byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        troca.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
        if (status != 204) {
            try (OutputStream saida = troca.getResponseBody()) {
                saida.write(bytes);
            }
        }
        troca.close();
    }

    private record RegistroOutbox(String id, String json, String status) {
    }
}
