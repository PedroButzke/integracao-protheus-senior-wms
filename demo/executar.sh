#!/usr/bin/env sh
# Compila e executa a demonstração (requer apenas Java 17 ou superior).
cd "$(dirname "$0")" || exit 1
rm -rf out
javac -encoding UTF-8 --release 17 -d out $(find src -name "*.java") || exit 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp out br.edu.unijui.integracao.Demonstracao "$@"
