package br.edu.unijui.integracao;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.function.BooleanSupplier;

/**
 * Demonstração do Plano de Integração Protheus x Senior WMS (fluxo F3: OP liberada -> separação no CD).
 *
 * Executar:  ./executar.sh            (modo automático)
 *            ./executar.sh --pausar   (espera ENTER entre os cenários - bom para apresentar)
 */
public class Demonstracao {

    private static final int PORTA_PROTHEUS = 18081;
    private static final int PORTA_SENIOR = 18082;

    private static boolean pausarEntreCenarios;
    private static final Scanner teclado = new Scanner(System.in);

    public static void main(String[] args) throws Exception {
        pausarEntreCenarios = args.length > 0 && args[0].equals("--pausar");

        Log.titulo("PROTÓTIPO - Integração TOTVS Protheus (local) x Senior WMS (nuvem) | Grupo 1 - UNIJUÍ");
        ProtheusSimulado protheus = new ProtheusSimulado(PORTA_PROTHEUS);
        SeniorWmsSimulado senior = new SeniorWmsSimulado(PORTA_SENIOR);
        // retry encurtado para a demo (produção: 5s, 30s, 2min, 10min)
        BrokerEmMemoria broker = new BrokerEmMemoria(2000, 4000, 6000, 8000);
        ServicoIntegracao servico = new ServicoIntegracao(broker,
                "http://127.0.0.1:" + PORTA_PROTHEUS + "/rest/api/integracao/v1",
                "http://127.0.0.1:" + PORTA_SENIOR + "/wmsx/simulado");

        protheus.iniciar();
        senior.iniciar();
        servico.iniciar();

        cenarioFluxoNormal(protheus);
        cenarioWmsForaDoAr(protheus, senior);
        cenarioMensagemDuplicada(servico);
        cenarioMensagemInvalida(protheus, broker);
        resumo(broker);

        servico.parar();
        broker.encerrar();
        senior.parar();
        protheus.parar();
        System.exit(0);
    }

    private static void cenarioFluxoNormal(ProtheusSimulado protheus) {
        pausar();
        Log.titulo("CENÁRIO 1 - Fluxo normal: OP liberada no Protheus -> separação no WMS -> transferência no Protheus");
        protheus.liberarOrdemProducao("00012301001", "PLT-9000", 5, itens("CHAPA-AC-3MM", 40, "PARAF-M12", 300));
        aguardar(() -> protheus.transferenciaRealizada("00012301001"), 15);
    }

    private static void cenarioWmsForaDoAr(ProtheusSimulado protheus, SeniorWmsSimulado senior) {
        pausar();
        Log.titulo("CENÁRIO 2 - Senior WMS fora do ar: a fábrica não para, a mensagem espera na fila (retry)");
        senior.definirForaDoAr(true);
        protheus.liberarOrdemProducao("00012401001", "PULV-3000", 2, itens("TUBO-QD-40", 12, "DISCO-CORTE-18", 4));
        dormir(5000);
        senior.definirForaDoAr(false);
        aguardar(() -> protheus.transferenciaRealizada("00012401001"), 20);
    }

    private static void cenarioMensagemDuplicada(ServicoIntegracao servico) {
        pausar();
        Log.titulo("CENÁRIO 3 - Mensagem reentregue: Idempotent Receiver evita separação/estoque em dobro");
        servico.simularReentrega("00012301001");
        dormir(2500);
    }

    private static void cenarioMensagemInvalida(ProtheusSimulado protheus, BrokerEmMemoria broker) {
        pausar();
        Log.titulo("CENÁRIO 4 - Mensagem inválida (produto sem cadastro no WMS) -> Dead Letter Channel");
        protheus.liberarOrdemProducao("00012501001", "PLT-9000", 1, itens("PECA-NAO-CADASTRADA", 1, "PARAF-M12", 10));
        aguardar(() -> broker.tamanho(BrokerEmMemoria.FILA_ERROS) > 0, 10);
    }

    private static void resumo(BrokerEmMemoria broker) {
        dormir(500);
        Log.titulo("RESUMO");
        System.out.println("  - Cenário 1: OP integrada e devolvida ao Protheus em poucos segundos (sem redigitação).");
        System.out.println("  - Cenário 2: WMS caiu, nenhuma mensagem perdida; entregue no retry quando voltou.");
        System.out.println("  - Cenário 3: reentrega descartada pelo Idempotent Receiver.");
        System.out.println("  - Cenário 4: mensagem inválida isolada na DLQ (" + BrokerEmMemoria.FILA_ERROS + "): "
                + broker.tamanho(BrokerEmMemoria.FILA_ERROS) + " mensagem(ns) aguardando análise da TI.");
        System.out.println();
    }

    // ------------------------------------------------------------------ utilitários

    private static Map<String, Integer> itens(Object... produtoEQuantidade) {
        Map<String, Integer> itens = new LinkedHashMap<>();
        for (int i = 0; i < produtoEQuantidade.length; i += 2) {
            itens.put((String) produtoEQuantidade[i], (Integer) produtoEQuantidade[i + 1]);
        }
        return itens;
    }

    private static void aguardar(BooleanSupplier condicao, int segundosMaximos) {
        long limite = System.currentTimeMillis() + segundosMaximos * 1000L;
        while (!condicao.getAsBoolean() && System.currentTimeMillis() < limite) {
            dormir(200);
        }
        dormir(800);
    }

    private static void pausar() {
        if (pausarEntreCenarios) {
            System.out.print("\n>>> ENTER para o próximo cenário...");
            teclado.nextLine();
        } else {
            dormir(1000);
        }
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
