package br.edu.unijui.integracao;

import br.edu.unijui.integracao.BrokerEmMemoria.ErroPermanente;
import br.edu.unijui.integracao.BrokerEmMemoria.ErroTemporario;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Serviço de Integração (Hub-and-Spoke). Em produção: Java 17 + Spring Boot em Docker, na VM da fábrica.
 *
 * Responsabilidades (cada uma em um método privado):
 *  - Adaptador Protheus: Polling Consumer da outbox ZW1 -> publica eventos no broker.
 *  - Adaptador Senior:   consome a fila, aplica Idempotent Receiver + Message Translator, chama a API do WMS.
 *  - Retornos do WMS:    Polling Consumer das pendências do WMS -> publica -> entrega ao Protheus.
 *
 * Só faz chamadas de SAÍDA (nenhuma porta aberta para a internet), como exige a restrição de rede.
 */
public class ServicoIntegracao {

    public static final String EXCHANGE_PROTHEUS = "protheus.eventos";
    public static final String EXCHANGE_WMS = "wms.eventos";
    public static final String FILA_PROTHEUS_PARA_WMS = "q.protheus-para-wms";
    public static final String FILA_WMS_PARA_PROTHEUS = "q.wms-para-protheus";

    private static final String CREDENCIAL_PROTHEUS = "Basic " + Base64.getEncoder()
            .encodeToString("integracao:senha-do-cofre".getBytes(StandardCharsets.UTF_8));
    private static final String TOKEN_SENIOR = "Bearer token-obtido-no-login-da-senior-x";
    private static final String CLIENT_ID_SENIOR = "agrometal-integracao";

    private final BrokerEmMemoria broker;
    private final String urlProtheus;
    private final String urlSenior;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ScheduledExecutorService agendador = Executors.newScheduledThreadPool(2);

    /** Idempotent Receiver: IDs já entregues. Em produção: tabela no banco do serviço. */
    private final Set<String> idsEntreguesAoSenior = ConcurrentHashMap.newKeySet();
    private final Set<String> idsEntreguesAoProtheus = ConcurrentHashMap.newKeySet();
    private final Map<String, String> ultimoEventoPublicado = new ConcurrentHashMap<>();
    private volatile boolean wmsRespondendo = true;

    public ServicoIntegracao(BrokerEmMemoria broker, String urlProtheus, String urlSenior) {
        this.broker = broker;
        this.urlProtheus = urlProtheus;
        this.urlSenior = urlSenior;
    }

    /** Orquestra a subida do serviço. */
    public void iniciar() {
        declararTopologia();
        agendador.scheduleWithFixedDelay(this::buscarPendenciasDoProtheus, 0, 1, TimeUnit.SECONDS);
        agendador.scheduleWithFixedDelay(this::buscarPendenciasDoSenior, 500, 1000, TimeUnit.MILLISECONDS);
        broker.consumir(FILA_PROTHEUS_PARA_WMS, this::entregarAoSenior);
        broker.consumir(FILA_WMS_PARA_PROTHEUS, this::entregarAoProtheus);
        Log.integracao("serviço no ar: polling Protheus e Senior a cada 1s, consumidores das filas ativos");
    }

    public void parar() {
        agendador.shutdownNow();
    }

    /** Só para a demonstração: simula o broker reentregando o mesmo evento (ex.: queda antes do ack). */
    public void simularReentrega(String numeroOp) {
        String evento = ultimoEventoPublicado.get(numeroOp);
        Log.broker("simulando REENTREGA do mesmo evento da OP " + numeroOp + " (ex.: conexão caiu antes do ack)");
        broker.publicar(EXCHANGE_PROTHEUS, "op.liberada", evento);
    }

    // ------------------------------------------------------------------ topologia

    private void declararTopologia() {
        broker.vincular(EXCHANGE_PROTHEUS, "op.#", FILA_PROTHEUS_PARA_WMS);
        broker.vincular(EXCHANGE_WMS, "separacao.#", FILA_WMS_PARA_PROTHEUS);
    }

    // ------------------------------------------------------------------ Protheus -> broker

    private void buscarPendenciasDoProtheus() {
        try {
            HttpResponse<String> resposta = enviar(requisicaoProtheus("/pendencias").GET().build());
            for (String pendencia : Json.dividirArray(resposta.body())) {
                publicarEventoDoProtheus(pendencia);
            }
        } catch (IOException e) {
            Log.erro("Protheus indisponível no polling, tento no próximo ciclo: " + e.getMessage());
        }
    }

    private void publicarEventoDoProtheus(String pendencia) throws IOException {
        String canonico = Tradutor.protheusParaCanonico(pendencia);
        Log.integracao("leu pendência " + Json.campo(pendencia, "ZW1_TIPO") + " da outbox (OP " + Json.campo(pendencia, "C2_NUM")
                + ") e traduziu para o modelo canônico");
        broker.publicar(EXCHANGE_PROTHEUS, "op.liberada", canonico);
        ultimoEventoPublicado.put(Json.campo(canonico, "numeroOp"), canonico);
        enviar(requisicaoProtheus("/pendencias/" + Json.campo(pendencia, "ZW1_ID") + "/enviado")
                .POST(HttpRequest.BodyPublishers.noBody()).build());
    }

    // ------------------------------------------------------------------ broker -> Senior WMS

    private void entregarAoSenior(String canonico) throws ErroTemporario, ErroPermanente {
        String idMensagem = Json.campo(canonico, "idMensagem");
        if (idsEntreguesAoSenior.contains(idMensagem)) {
            Log.integracao("IDEMPOTENT RECEIVER: mensagem " + abreviar(idMensagem) + " já foi entregue -> descartada (sem separação em dobro)");
            return;
        }
        String corpoSenior = Tradutor.canonicoParaSenior(canonico);
        HttpResponse<String> resposta = chamarSenior(corpoSenior);
        tratarRespostaDoSenior(resposta, idMensagem, Json.campo(canonico, "numeroOp"));
    }

    private HttpResponse<String> chamarSenior(String corpo) throws ErroTemporario {
        try {
            return enviar(requisicaoSenior("/ordens-separacao")
                    .POST(HttpRequest.BodyPublishers.ofString(corpo)).build());
        } catch (IOException e) {
            throw new ErroTemporario("sem conexão com a Senior X Platform");
        }
    }

    private void tratarRespostaDoSenior(HttpResponse<String> resposta, String idMensagem, String numeroOp)
            throws ErroTemporario, ErroPermanente {
        int status = resposta.statusCode();
        if (status == 201) {
            idsEntreguesAoSenior.add(idMensagem);
            Log.integracao("entregou a OP " + numeroOp + " ao Senior WMS (HTTP 201) -> ACK");
            return;
        }
        if (status == 422 || status == 400 || status == 401) {
            throw new ErroPermanente("WMS recusou a OP " + numeroOp + " (HTTP " + status + "): " + resposta.body());
        }
        throw new ErroTemporario("WMS respondeu HTTP " + status);
    }

    // ------------------------------------------------------------------ Senior WMS -> broker

    private void buscarPendenciasDoSenior() {
        try {
            HttpResponse<String> resposta = enviar(requisicaoSenior("/pendencias").GET().build());
            if (resposta.statusCode() != 200) {
                registrarWmsIndisponivel("HTTP " + resposta.statusCode());
                return;
            }
            wmsRespondendo = true;
            for (String pendencia : Json.dividirArray(resposta.body())) {
                publicarRetornoDoSenior(pendencia);
            }
        } catch (IOException e) {
            registrarWmsIndisponivel(e.getMessage());
        }
    }

    private void publicarRetornoDoSenior(String pendencia) throws IOException {
        String canonico = Tradutor.seniorParaCanonico(pendencia);
        Log.integracao("buscou retorno SEPARACAO_CONCLUIDA no WMS (correlação " + Json.campo(canonico, "idCorrelacao") + ")");
        broker.publicar(EXCHANGE_WMS, "separacao.concluida", canonico);
        enviar(requisicaoSenior("/pendencias/" + Json.campo(pendencia, "idPendencia") + "/confirmar")
                .POST(HttpRequest.BodyPublishers.noBody()).build());
    }

    private void registrarWmsIndisponivel(String motivo) {
        if (wmsRespondendo) {
            Log.integracao("polling de retornos do WMS sem resposta (" + motivo + ") - segue tentando, nada se perde");
        }
        wmsRespondendo = false;
    }

    // ------------------------------------------------------------------ broker -> Protheus

    private void entregarAoProtheus(String canonico) throws ErroTemporario, ErroPermanente {
        String idMensagem = Json.campo(canonico, "idMensagem");
        if (idsEntreguesAoProtheus.contains(idMensagem)) {
            Log.integracao("IDEMPOTENT RECEIVER: retorno " + abreviar(idMensagem) + " já aplicado no Protheus -> descartado");
            return;
        }
        try {
            HttpResponse<String> resposta = enviar(requisicaoProtheus("/separacoes")
                    .POST(HttpRequest.BodyPublishers.ofString(Tradutor.canonicoParaProtheus(canonico))).build());
            if (resposta.statusCode() == 201) {
                idsEntreguesAoProtheus.add(idMensagem);
                Log.integracao("retorno entregue ao Protheus (HTTP 201) -> ACK. Ciclo da OP "
                        + Json.campo(canonico, "numeroOp") + " fechado!");
                return;
            }
            if (resposta.statusCode() / 100 == 4) {
                throw new ErroPermanente("Protheus recusou (HTTP " + resposta.statusCode() + ")");
            }
            throw new ErroTemporario("Protheus respondeu HTTP " + resposta.statusCode());
        } catch (IOException e) {
            throw new ErroTemporario("Protheus indisponível");
        }
    }

    // ------------------------------------------------------------------ HTTP

    private HttpRequest.Builder requisicaoProtheus(String caminho) {
        return HttpRequest.newBuilder(URI.create(urlProtheus + caminho))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", CREDENCIAL_PROTHEUS)
                .header("tenantId", "01,0101")
                .header("Content-Type", "application/json");
    }

    private HttpRequest.Builder requisicaoSenior(String caminho) {
        return HttpRequest.newBuilder(URI.create(urlSenior + caminho))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", TOKEN_SENIOR)
                .header("client_id", CLIENT_ID_SENIOR)
                .header("Content-Type", "application/json");
    }

    private HttpResponse<String> enviar(HttpRequest requisicao) throws IOException {
        try {
            return http.send(requisicao, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrompido", e);
        }
    }

    private static String abreviar(String id) {
        return id == null ? "?" : id.substring(0, Math.min(8, id.length()));
    }
}
