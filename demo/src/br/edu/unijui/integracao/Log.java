package br.edu.unijui.integracao;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Log colorido no console, um prefixo por "sistema", para a demonstração ficar legível no telão. */
public final class Log {

    private static final String RESET = "\u001B[0m";
    private static final String AZUL = "\u001B[34m";
    private static final String VERDE = "\u001B[32m";
    private static final String AMARELO = "\u001B[33m";
    private static final String ROXO = "\u001B[35m";
    private static final String VERMELHO = "\u001B[31m";
    private static final String NEGRITO = "\u001B[1m";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final boolean usarCores = System.getenv("SEM_CORES") == null;

    private Log() {
    }

    public static void protheus(String texto) {
        escrever(AZUL, "PROTHEUS  ", texto);
    }

    public static void integracao(String texto) {
        escrever(ROXO, "INTEGRACAO", texto);
    }

    public static void broker(String texto) {
        escrever(AMARELO, "BROKER    ", texto);
    }

    public static void wms(String texto) {
        escrever(VERDE, "SENIOR WMS", texto);
    }

    public static void erro(String texto) {
        escrever(VERMELHO, "ERRO      ", texto);
    }

    public static void titulo(String texto) {
        String linha = "=".repeat(78);
        System.out.println();
        System.out.println(cor(NEGRITO) + linha);
        System.out.println("  " + texto);
        System.out.println(linha + cor(RESET));
    }

    private static synchronized void escrever(String corPrefixo, String prefixo, String texto) {
        System.out.println(LocalTime.now().format(HORA) + " " + cor(corPrefixo) + "[" + prefixo + "]" + cor(RESET) + " " + texto);
    }

    private static String cor(String codigo) {
        return usarCores ? codigo : "";
    }
}
