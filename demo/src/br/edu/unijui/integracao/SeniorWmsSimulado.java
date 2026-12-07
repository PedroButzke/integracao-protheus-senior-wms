package br.edu.unijui.integracao;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Simula o Senior WMS (Gestão de Armazenagem | WMS, na Senior X Platform - nuvem).
 *
 * A API real fica em api.senior.com.br e exige os cabeçalhos "Authorization: Bearer <token>" e "client_id".
 * Os caminhos abaixo são SIMULADOS (inspirados nos domínios do WMS-X: expedição/separação e hub de pendências),
 * apenas para a demonstração:
 *
 *   POST /wmsx/simulado/ordens-separacao             cria ordem de separação
 *   GET  /wmsx/simulado/pendencias                   retornos aguardando o ERP (ex.: separação concluída)
 *   POST /wmsx/simulado/pendencias/{id}/confirmar    ERP confirma que consumiu o retorno
 */
public class SeniorWmsSimulado {

    private static final String BASE = "/wmsx/simulado";

    /** Produtos já cadastrados no WMS (fluxo F1). Item fora daqui = erro de negócio (422). */
    private final Set<String> produtosCadastrados = Set.of("CHAPA-AC-3MM", "PARAF-M12", "DISCO-CORTE-18", "TUBO-QD-40");

    private final Map<String, String> pendenciasDeRetorno = new ConcurrentHashMap<>();
    private final ScheduledExecutorService operadorDoCd = Executors.newSingleThreadScheduledExecutor();
    private final HttpServer servidor;
    private volatile boolean foraDoAr = false;

    public SeniorWmsSimulado(int porta) throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", porta), 0);
        servidor.createContext(BASE + "/ordens-separacao", this::tratarOrdemSeparacao);
        servidor.createContext(BASE + "/pendencias", this::tratarPendencias);
    }

    public void iniciar() {
        servidor.start();
        Log.wms("API (simulada) no ar em http://127.0.0.1:" + servidor.getAddress().getPort() + BASE);
    }

    public void parar() {
        servidor.stop(0);
        operadorDoCd.shutdownNow();
    }

    public void definirForaDoAr(boolean foraDoAr) {
        this.foraDoAr = foraDoAr;
        if (foraDoAr) {
            Log.erro("Senior WMS FORA DO AR (simulando queda da nuvem/internet) - respondendo HTTP 503");
        } else {
            Log.wms("Senior WMS VOLTOU ao ar");
        }
    }

    private void tratarOrdemSeparacao(HttpExchange troca) throws IOException {
        if (foraDoAr) {
            responder(troca, 503, "{\"erro\":\"servico indisponivel\"}");
            return;
        }
        if (!autenticado(troca)) {
            responder(troca, 401, "{\"erro\":\"token ou client_id ausente\"}");
            return;
        }
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String codigoOrdem = Json.campo(corpo, "codigoOrdem");
        List<String> itens = Json.objetosDoArray(corpo, "itens");

        List<String> desconhecidos = itens.stream()
                .map(item -> Json.campo(item, "sku"))
                .filter(sku -> !produtosCadastrados.contains(sku))
                .toList();
        if (!desconhecidos.isEmpty()) {
            Log.wms("rejeitou a ordem " + codigoOrdem + ": SKU não cadastrado " + desconhecidos);
            responder(troca, 422, "{\"erro\":\"sku nao cadastrado\",\"skus\":" + desconhecidos.stream()
                    .map(Json::texto).collect(Collectors.joining(",", "[", "]")) + "}");
            return;
        }

        Log.wms("ordem de separação " + codigoOrdem + " criada com " + itens.size() + " item(ns) - enviada aos coletores do CD");
        responder(troca, 201, "{\"codigoOrdem\":" + Json.texto(codigoOrdem) + ",\"situacao\":\"LIBERADA_PARA_SEPARACAO\"}");

        // simula o operador separando com o coletor e o WMS gerando a pendência de retorno para o ERP
        operadorDoCd.schedule(() -> separacaoConcluida(corpo), 1500, TimeUnit.MILLISECONDS);
    }

    private void separacaoConcluida(String ordem) {
        String idPendencia = UUID.randomUUID().toString();
        String itens = Json.objetosDoArray(ordem, "itens").stream()
                .map(i -> "{\"sku\":" + Json.texto(Json.campo(i, "sku")) + ",\"quantidadeSeparada\":" + Json.campo(i, "quantidade") + "}")
                .collect(Collectors.joining(","));
        String pendencia = "{\"idPendencia\":" + Json.texto(idPendencia)
                + ",\"tipo\":\"SEPARACAO_CONCLUIDA\""
                + ",\"codigoOrdem\":" + Json.texto(Json.campo(ordem, "codigoOrdem"))
                + ",\"referenciaExterna\":" + Json.texto(Json.campo(ordem, "referenciaExterna"))
                + ",\"itens\":[" + itens + "]}";
        pendenciasDeRetorno.put(idPendencia, pendencia);
        Log.wms("operador separou a ordem " + Json.campo(ordem, "codigoOrdem") + " no coletor -> pendência SEPARACAO_CONCLUIDA aguardando o ERP");
    }

    private void tratarPendencias(HttpExchange troca) throws IOException {
        if (foraDoAr) {
            responder(troca, 503, "{\"erro\":\"servico indisponivel\"}");
            return;
        }
        if (!autenticado(troca)) {
            responder(troca, 401, "{\"erro\":\"token ou client_id ausente\"}");
            return;
        }
        String caminho = troca.getRequestURI().getPath();
        if ("GET".equals(troca.getRequestMethod())) {
            responder(troca, 200, pendenciasDeRetorno.values().stream().collect(Collectors.joining(",", "[", "]")));
            return;
        }
        if ("POST".equals(troca.getRequestMethod()) && caminho.endsWith("/confirmar")) {
            String id = caminho.replace(BASE + "/pendencias/", "").replace("/confirmar", "");
            pendenciasDeRetorno.remove(id);
            responder(troca, 204, "");
            return;
        }
        responder(troca, 405, "{\"erro\":\"metodo nao suportado\"}");
    }

    private boolean autenticado(HttpExchange troca) {
        String autorizacao = troca.getRequestHeaders().getFirst("Authorization");
        String clientId = troca.getRequestHeaders().getFirst("client_id");
        return autorizacao != null && autorizacao.startsWith("Bearer ") && clientId != null;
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
}
