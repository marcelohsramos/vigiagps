#!/bin/bash
# Testa as regras no computador, sem celular. Leva uns 20 segundos.
cd "$(dirname "$0")"
J="$(cygpath -m "$JAVA_HOME")/bin"; T=build/teste; mkdir -p "$T"
"$J/javac.exe" -encoding UTF-8 -d "$T" src/br/vigiagps/app/{Detector,Termostato,Aquecedor,Sensores,Trava,Avisos}.java test/*.java || exit 1
pids=()
for p in "TesteCalor regras" "TesteCalor uso" "TesteCalor parada" "TesteTrava" "TesteAviso"; do
  "$J/java.exe" -Dstdout.encoding=UTF-8 -cp "$T" br.vigiagps.app.$p > "$T/${p// /-}.txt" 2>&1 & pids+=($!)
done
erro=0; for i in "${pids[@]}"; do wait "$i" || erro=1; done
cat "$T"/*.txt
[ $erro = 0 ] && echo "TODOS OS TESTES PASSARAM" || echo "TEVE FALHA"
exit $erro
