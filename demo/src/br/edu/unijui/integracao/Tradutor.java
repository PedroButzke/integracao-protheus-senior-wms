package br.edu.unijui.integracao;

import java.time.OffsetDateTime;
import java.util.stream.Collectors;

/**
 * Padrão Message Translator + Canonical Data Model.
 *
 *   Protheus (C2_NUM, D4_COD...)  <->  MODELO CANÔNICO  <->  Senior WMS (codigoOrdem, sku...)
 *
 * Cada sistema só conhece o próprio formato. Se amanhã o WMS for trocado,
 * só os métodos "...Senior" mudam; o lado do Protheus fica intacto.
 */
public final class Tradutor {

    private Tradutor() {
    }

    /** Pendência da outbox ZW1 do Protheus -> evento canônico. */
    public static String protheusParaCanonico(String pendenciaProtheus) {
        String numeroOp = Json.campo(pendenciaProtheus, "C2_NUM");
        String itens = Json.objetosDoArray(pendenciaProtheus, "empenhos").stream()
                .map(e -> "{\"produto\":" + Json.texto(Json.campo(e, "D4_COD")) + ",\"quantidade\":" + Json.campo(e, "D4_QUANT") + "}")
                .collect(Collectors.joining(","));
        return "{\"idMensagem\":" + Json.texto(Json.campo(pendenciaProtheus, "ZW1_ID"))
                + ",\"tipoEvento\":" + Json.texto(Json.campo(pendenciaProtheus, "ZW1_TIPO"))
                + ",\"origem\":\"PROTHEUS\""
                + ",\"dataHora\":" + Json.texto(OffsetDateTime.now().toString())
                + ",\"idCorrelacao\":" + Json.texto("OP-" + numeroOp)
                + ",\"dados\":{\"numeroOp\":" + Json.texto(numeroOp)
                + ",\"produtoAcabado\":" + Json.texto(Json.campo(pendenciaProtheus, "C2_PRODUTO"))
                + ",\"quantidade\":" + Json.campo(pendenciaProtheus, "C2_QUANT")
                + ",\"armazemDestino\":" + Json.texto(Json.campo(pendenciaProtheus, "C2_LOCAL"))
                + ",\"itens\":[" + itens + "]}}";
    }

    /** Evento canônico OP_LIBERADA -> corpo da ordem de separação no Senior WMS. */
    public static String canonicoParaSenior(String canonico) {
        String itens = Json.objetosDoArray(canonico, "itens").stream()
                .map(i -> "{\"sku\":" + Json.texto(Json.campo(i, "produto")) + ",\"quantidade\":" + Json.campo(i, "quantidade") + "}")
                .collect(Collectors.joining(","));
        return "{\"codigoOrdem\":" + Json.texto("SEP-" + Json.campo(canonico, "numeroOp"))
                + ",\"tipo\":\"SEPARACAO_PARA_PRODUCAO\""
                + ",\"depositante\":\"AGROMETAL\""
                + ",\"referenciaExterna\":" + Json.texto(Json.campo(canonico, "idCorrelacao"))
                + ",\"itens\":[" + itens + "]}";
    }

    /** Pendência de retorno do Senior WMS -> evento canônico SEPARACAO_CONCLUIDA. */
    public static String seniorParaCanonico(String pendenciaSenior) {
        String idCorrelacao = Json.campo(pendenciaSenior, "referenciaExterna");
        String itens = Json.objetosDoArray(pendenciaSenior, "itens").stream()
                .map(i -> "{\"produto\":" + Json.texto(Json.campo(i, "sku")) + ",\"quantidade\":" + Json.campo(i, "quantidadeSeparada") + "}")
                .collect(Collectors.joining(","));
        return "{\"idMensagem\":" + Json.texto(Json.campo(pendenciaSenior, "idPendencia"))
                + ",\"tipoEvento\":\"SEPARACAO_CONCLUIDA\""
                + ",\"origem\":\"SENIOR_WMS\""
                + ",\"dataHora\":" + Json.texto(OffsetDateTime.now().toString())
                + ",\"idCorrelacao\":" + Json.texto(idCorrelacao)
                + ",\"dados\":{\"numeroOp\":" + Json.texto(idCorrelacao.replace("OP-", ""))
                + ",\"itens\":[" + itens + "]}}";
    }

    /** Evento canônico SEPARACAO_CONCLUIDA -> corpo da API TLPP do Protheus (transferência MATA261). */
    public static String canonicoParaProtheus(String canonico) {
        String itens = Json.objetosDoArray(canonico, "itens").stream()
                .map(i -> "{\"D3_COD\":" + Json.texto(Json.campo(i, "produto")) + ",\"D3_QUANT\":" + Json.campo(i, "quantidade") + "}")
                .collect(Collectors.joining(","));
        return "{\"numeroOp\":" + Json.texto(Json.campo(canonico, "numeroOp"))
                + ",\"armazemOrigem\":\"CD\",\"armazemDestino\":\"PR\""
                + ",\"itens\":[" + itens + "]}";
    }
}
