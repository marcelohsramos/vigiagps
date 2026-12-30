# Vigia do GPS

App para Android que **acompanha o GPS e a temperatura do celular, avisa quando algo dá errado e esquenta o aparelho de leve** para tentar evitar que o GPS trave com o frio.

Nasceu por causa de um Galaxy S25 Ultra em que o GPS para de achar satélites quando o celular esfria, por exemplo na saída do ar-condicionado do carro, e só volta depois de reiniciar.

> **É um experimento.** Foi feito e testado em um único aparelho. Não conserta o defeito, não destrava o GPS e não substitui a assistência técnica. Em viagem, tenha outro GPS de reserva.

## O problema

Nas medições feitas nesse aparelho:

| Situação | Processador | Rádio | Bateria | GPS |
|---|---|---|---|---|
| Vento de soprador, sem o app | 35,2 °C | 36,1 °C | 32,4 °C | Travou em cerca de 1 min |
| Vento de soprador, com o app (versão 1.2) | 46,9 °C | 46,8 °C | 33,8 °C | Não travou em cerca de 3 min |

A bateria esfriou nos dois casos. A diferença foi o processador e o rádio, que o app manteve quentes. Por isso o app cuida deles, e não só da bateria. Foi **um teste de cada**, então é um bom sinal e não uma prova.

## Como funciona

1. **Lê os sensores a cada 2 segundos:** processador, rádio, bateria e superfície.
2. **Acompanha os satélites:** quantos o celular vê, quantos usa e a força do sinal.
3. **Esquenta quando precisa.** O calor vem do próprio processador fazendo contas, e passa para o rádio, que fica perto. Dois núcleos ficam livres, para não atrapalhar o Maps.
4. **Avisa por voz e notificação** se o rádio do GPS cair abaixo de **39 °C** (as travas começam perto de 37 °C), se o GPS perder os satélites e quando ele voltar.
5. **Grava cada trava** com tudo o que aconteceu nos 10 minutos antes.

### Controle do calor

O app tenta manter o processador e o rádio **entre 42 e 45 °C**.

| Processador e rádio | O que o app faz |
|---|---|
| Um dos dois abaixo de 40 °C | Esquenta forte |
| Entre 42 e 45 °C | Só segura |
| Acima de 45 °C | Vai diminuindo |
| Um dos dois em 50 °C | Para, e só volta em 46 °C |

Se a bateria cair 0,5 °C em 20 segundos, ele entende que bateu vento e aumenta o calor na hora, antes de o rádio esfriar.

### Quando ele para de esquentar

- Bateria em **40 °C** ou superfície em **44 °C**. Volta quando a bateria baixar para 38 °C e a superfície para 41 °C. Antes disso, o calor já zera com a bateria em 38,8 °C.
- Android avisando de aquecimento grave.
- Carga em **10% ou menos**, fora do carregador. Em 30% ele já avisa para conectar.
- Carro parado há **1 hora**. Volta sozinho quando andar.
- **20 horas** ligado.

Em todos esses casos, menos o último, ele continua vigiando e avisando.

### Quando o GPS trava

1. Ele esquenta o máximo que os limites de segurança deixam, por **2 minutos**, e avisa que está tentando destravar.
2. Se o GPS voltar, ele avisa e grava de quanto para quanto o rádio foi.
3. Se não voltar em 2 minutos, aí sim ele pede para reiniciar o celular.

Em "Só vigiar" ele não esquenta: pede para tocar em Parar e depois em Vou dirigir.

### Se o app parar no meio do caminho

Se o Android fechar o app, ele tenta voltar sozinho em uns 20 segundos. Se não conseguir, ou se o celular reiniciar, aparece o aviso "Vigia desligado", e um toque liga tudo de novo do jeito que estava.

### O que cada situação do GPS quer dizer

| Na tela | Significado |
|---|---|
| GPS bom | 4 satélites ou mais em uso |
| Sinal fraco | 15 segundos com menos de 4 em uso |
| GPS sem satélites | 30 segundos vendo menos de 3 |

**Túnel e garagem parecem uma trava.** O app separa depois, pelo jeito que o GPS voltou: sozinho ou só reiniciando.

## Como usar

- **Vou dirigir:** vigia e esquenta. Ligue uns minutos antes de sair, com o carregador conectado, e espere aparecer "Já pode sair".
- **Só vigiar, sem esquentar:** mostra e grava tudo, sem gerar calor.
- **Parar:** desliga tudo. Use ao chegar, porque calor o dia inteiro desgasta a bateria.

### Aba Travas

Funciona nos dois modos. Cada trava vira um cartão com:

- data e hora do último satélite;
- temperatura do rádio, do processador e da bateria, e satélites, **10, 5, 3 e 1 minuto antes e na hora**;
- quanto o app estava esquentando, carga da bateria e se estava no carregador;
- se o carro estava andando e a que velocidade;
- o lugar, com um botão para abrir no mapa;
- como voltou: sozinho, sem reiniciar ou só reiniciando.

No topo fica um resumo com a faixa de temperatura do rádio nas travas de verdade.

## Instalação

Precisa de Android 12 ou mais novo, um computador com `adb` e a Depuração USB ligada no celular.

```
adb install vigia-gps.apk
adb shell pm grant br.vigiagps.app android.permission.DUMP
```

O segundo comando libera a leitura do processador e do rádio, que o Android não dá para apps comuns. **Sem ele, o app só enxerga a bateria, cerca de uma vez por minuto, e limita o calor a 40%.**

Depois, em Configurações > Apps > Vigia do GPS > Bateria, escolha **Sem restrições**, para o sistema não fechar o app no meio da viagem. Quando terminar, desligue a Depuração USB.

Os nomes dos sensores são os da Samsung. Em outras marcas, o app pode funcionar só com a bateria.

## Privacidade

- O app **não tem permissão de internet**. Nada sai do celular sozinho.
- O lugar só é gravado **quando o GPS trava**, dentro do próprio app.
- O botão Compartilhar da aba Travas **não inclui o lugar**.
- "Apagar" remove as travas ou o histórico, conforme a aba aberta.

## O que ele não faz

- **Não garante destravar.** No aparelho testado, esquentar logo depois da trava resolveu 5 de 6 vezes. Nas 2 vezes em que o GPS já estava travado fazia tempo, só voltou reiniciando.
- **Não segura ar gelado direto no celular.** No teste mais frio, com a bateria em 27 °C, o rádio caiu para 36,9 °C mesmo com calor no máximo. Deixe o aparelho longe da saída de ar.
- Não conserta o celular. O defeito continua, o app só contorna. O teste seguido mais longo até agora foi de 23 minutos, sem nenhuma trava.

## Para mexer no código

É Java puro, sem Gradle e sem bibliotecas. Os scripts são para Windows com Git Bash, JDK (`JAVA_HOME`), Android SDK com build-tools 36.0.0 e plataforma android-37.0.

```
bash montar.sh    # monta o vigia-gps.apk
bash testar.sh    # testa as regras no computador
```

O `montar.sh` assina com a chave de testes do Android (`~/.android/debug.keystore`). O APK pronto é uma versão de testes (`debuggable`), para dar para ler os registros pelo cabo.

| Arquivo | O que faz |
|---|---|
| `Termostato.java` | Decide quanto esquentar, de 0 a 100%, e quando parar |
| `Aquecedor.java` | Gera o calor. Para sozinho se ficar 15 segundos sem ordem |
| `Sensores.java` | Lê as temperaturas |
| `Detector.java` | Decide se o GPS está bom, fraco ou travado, e quando avisar |
| `Trava.java` | Monta o registro e o cartão de cada trava |
| `Avisos.java` | O que mandar fazer quando o GPS trava |
| `Religar.java` | Avisa se o Vigia parou sem ninguém mandar |
| `Registro.java` | Guarda os arquivos dentro do app |
| `VigiaService.java` | Junta tudo e roda com a tela apagada |
| `MainActivity.java` | A tela |

`Termostato`, `Detector`, `Trava`, `Avisos`, `Sensores` e `Aquecedor` não dependem do Android, por isso dá para testar no computador.

Para ler as travas pelo cabo (o arquivo tem o lugar de cada uma, não publique):

```
adb shell run-as br.vigiagps.app cat files/travas.txt
```
