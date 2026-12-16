# Hell’s Gate para Android · Pixel Code

Versão de teste 0.8.8-pixel.13, código 25. Android 10 ou superior, ARM64, Vulkan 1.1.
O pacote `dev.pixelcode.hellsgate` pode coexistir com o original. Cada instalação tem seus
próprios arquivos, saves, configurações e caches. O aplicativo não contém a mídia do jogo.

## Primeiro uso

1. Em **Importar jogo**, escolha a pasta extraída de sua cópia de Xbox 360 com `default.xex`.
2. Para XEX2 sem criptografia com o marcador de inicialização compatível, o launcher usa o executável diretamente. Ao jogar, uma atualização redundante é preservada como `default.xexp.disabled` na cópia interna. Para a versão base, se faltar `default.xexp`, toque em **Selecionar TU2**. Selecione esse arquivo ou o
   [ZIP portátil 0.8.8-beta](https://github.com/florinp93/hells-gate-recomp/releases/download/v0.8.8-beta/DantesInferno-0.8.8-beta-portable.zip).
   A importação separada confere o SHA-256 do TU2 antes de copiar o jogo. Se ambos os arquivos
   já estiverem juntos, o fluxo anterior continua disponível. O runtime verifica a compatibilidade.
3. Para migrar o progresso, exporte os saves do outro aplicativo. Em **Arquivos → Importar saves**
   selecione a pasta com o diretório `454108CF`. Arquivos STFS avulsos precisam ser extraídos.
4. Toque em **Jogar**. No modo com atualização separada, o launcher compara a assinatura do executável com a origem esperada pelo TU2. Em caso de divergência, use **Trocar XEX** para selecionar um default.xex compatível da sua cópia. A troca preserva os demais dados. Essa conferência não valida o conteúdo completo do jogo. O controle virtual pode ser ocultado. Controles físicos continuam disponíveis.

## Perfis

| Perfil | Resolução interna | Meta | Compilação | Ampliação |
| --- | --- | --- | --- | --- |
| Estável, inicial | 960 × 540 | 30 FPS | 2 threads | Bilinear |
| Desempenho | 800 × 450 | 60 FPS | Automática | Bilinear |
| Qualidade | 1280 × 720 | 30 FPS | Automática | SGSR |
| Original | 1280 × 720 | 60 FPS | Automática | Bilinear |

Em **Desempenho → Resolução interna**, escolha 360p, 450p, 540p, 630p ou 720p.
O limite de 30 FPS altera a simulação e pode tornar os menus mais lentos.

## Teste 13 · Launcher Pixel Code

Toque na abertura para pular. Use o direcional, A para confirmar e B para voltar.
Em Configurações, Limbo contém vídeo, Ira contém os perfis anteriores e as comparações
de resolução e Heresia reúne os ajustes experimentais. O launcher suspende o sensor
e as partículas ao entrar no jogo. A economia de bateria desliga o movimento.

- Edge 30 Ultra seleciona o driver do sistema, 540p, 30 FPS e SGSR.
- Qualidade mantém o driver escolhido com 720p, 30 FPS e SGSR.
- Experimental requer Turnip identificado e seleciona 540p, 60 FPS e passes
  clássicos. Pode haver travamentos ou falhas de imagem. A taxa é uma meta.

O painel inicial mostra a média da partida anterior e os dados atuais da bateria.
O diagnóstico procura a última falha nos dois registros disponíveis. A temperatura
é da bateria, quando informada pelo Android. Compartilhar log salva uma cópia
em Downloads/HellsGate e abre o seletor de compartilhamento do sistema.

## Teste 12

Em **Desempenho → Comparar resoluções**, cada uma das duas linhas oferece 360p,
450p, 540p, 630p e 720p. Ao tocar em uma opção, o launcher salva a resolução e a
meta da linha (30 ou 60 FPS), mantém o driver selecionado e aplica os demais ajustes
do perfil Original. A proporção e a compilação ficam automáticas, com filtro bilinear,
renderização dinâmica e sem opções experimentais, contador ou análise avançada.
Em 720p a partida continua usando o modo nativo, sem enviar `render_resolution`.
As outras quatro opções usam o suporte a dimensões do motor 0.8.8-beta.

**Reaproveitar cache Vulkan na primeira execução** vem ativado. Ao abrir uma
resolução abaixo de 720p com os ajustes de comparação e sem pasta de cache local,
o launcher pode copiar o arquivo `.vkpc` de outra resolução. A partida anterior
precisa ter terminado pelo menu, com o mesmo driver e renderização dinâmica.
O launcher confere o tamanho registrado, o cabeçalho e o nome do arquivo. O motor
confere o UUID do driver em uso. A cópia preserva a origem e não substitui arquivos
existentes. O modo de referência e o HD nunca recebem essa cópia.

O resumo do diagnóstico identifica o encerramento pelo menu quando o motor
registra a sequência completa de saída sem falha na fila ou perda do dispositivo.
Para partidas longas, informa também o desempenho das amostras completas mais
próximas dos últimos 60 segundos e o estado inicial do cache Vulkan.

## Teste 11

A inicialização do Android é uma hipótese em investigação. O fechamento do Teste 10
ainda precisa ser classificado pelo registro da própria sessão.

**Testar padrão oficial** inicia uma partida em 720p nativo, com meta de 60 FPS,
proporção automática, filtro bilinear, contador desligado e sem opções experimentais.
O botão usa o driver selecionado e um cache independente. A escolha dura uma partida.
**Jogar** continua usando o perfil salvo com todos os tamanhos de imagem disponíveis.

A primeira partida após iniciar o processo usa a mesma atividade e o mesmo processo
do launcher, como no Android original. Uma falha nativa nessa partida pode encerrar
também o launcher. Se o processo já hospedou uma partida, as próximas usam uma atividade
privada em `:game` para abrir novamente o SDL e o driver. O carregador Vulkan guarda
o primeiro driver escolhido com `std::call_once`. O código de encerramento do Pixel
só finaliza explicitamente o processo privado.

O launcher conserva o último diagnóstico e o anterior. O arquivo `partida.txt` registra
o pedido antes de carregar SDL, incluindo o perfil, o tamanho, a versão, o processo e o
driver solicitado. Em Android 11 ou superior, quando disponível, o resumo consulta o
motivo de saída informado pelo sistema e confere o processo, PID e horário. Um sinal de
encerramento sozinho não identifica uma falha de Vulkan.

## Base nativa do Teste 10

O Teste 9 registrou uma perda do dispositivo Vulkan no envio de comandos em 720p.
Já havia 2.637 envios concluídos quando o envio 2.638 falhou no quadro 1.143.
Naquele momento a compilação assíncrona estava desligada, com passes clássicos e
serialização por quadro. O registro identifica o ponto em que o erro apareceu.
A operação que provocou a falha da GPU pode ter ocorrido antes.

O APK do Teste 10 usa as nove bibliotecas ARM64 do
[Hell’s Gate 0.8.8-beta](https://github.com/florinp93/hells-gate-recomp/releases/tag/v0.8.8-beta).
A compilação compara cada biblioteca com a original após assinar o APK. Os patches
experimentais de runtime, GPU, SDL e diagnóstico ficam disponíveis no repositório
para testes isolados. A saída estéreo experimental e o seletor de compilação síncrona
do Teste 9 saíram desta compilação. A escolha manual de threads é independente por resolução.

- **Original** restaura a configuração de referência, mantém o driver selecionado e
  volta à proporção automática. Desliga o contador de FPS, TU_DEBUG, a captura de
  logcat, a medição de GPU e os ajustes experimentais.
- Nos Testes 10 e 11, **Comparar resolução** usava filtro bilinear, 30 FPS e
  compilação automática em 540p, 630p e 720p. O perfil Estável conserva as duas threads em 540p.
- Em 720p o jogo escolhe seu tamanho nativo. As demais opções usam o parâmetro
  `render_resolution` da base. A seleção permanece após uma falha.
- O cache novo fica separado por tamanho, driver e modo de renderização.
  A primeira sessão de cada combinação pode apresentar pausas de compilação.
  As pastas de jogo, saves e driver continuam no mesmo lugar.

### Validação no aparelho

Instale sobre o Teste 12 e mantenha o mesmo driver da partida bem-sucedida em HD.
Em **Configurações → Ira → Comparar resoluções**, selecione 630p na linha de 60 FPS e inicie em **Jogar**.
Repita o mesmo trecho com 540p e 720p nessa linha. **Testar padrão oficial** sempre
inicia em 720p e usa um cache separado. Para comparar desempenho, repita o mesmo
trecho na segunda execução de cada modo. Exporte também a primeira tentativa se falhar.

Use **Diagnóstico → Exportar diagnóstico ZIP** para a sessão mais recente ou
**Exportar partida anterior** para a tentativa imediatamente anterior, quando existente.
O ZIP inclui o resumo, o log do SDK e, quando disponível, o registro Android da sessão
em Downloads. Pode conter caminhos locais e informações de hardware. Os arquivos de
jogo, saves e caches ficam de fora.

O registro Android indica o tamanho solicitado e o driver escolhido. O log do SDK
confirma a biblioteca Vulkan carregada. Em resoluções menores, procure `RENDER SIZE`
para verificar a alteração feita pelo jogo. O modo nativo não gera essa mensagem.
O resumo divide o total de quadros pelo tempo das amostras `PERF: guest` da versão
oficial. Usa a diferença entre horários consecutivos quando compatível com a
duração arredondada informada pelo motor. Os logs antigos com amostras
`PIXEL guest` conservam P95 e P99 e têm prioridade para evitar dupla contagem.

## Montar o APK do Teste 13 no Linux

Use JDK 21, Python 3, Android SDK 35 e build-tools 35.0.0. Defina `ANDROID_HOME`.
O script precisa das fontes Java do SDL na revisão do ReXGlue v0.10.0. Em uma cópia
nova do repositório, execute os comandos abaixo na raiz.

```bash
sdk=thirdparty/rexglue-sdk
git clone --branch v0.10.0 --depth 1 https://github.com/rexglue/rexglue-sdk.git "$sdk"
git -C "$sdk" submodule update --init --depth 1 -- thirdparty/sdl3
bash android/build-pixel.sh /path/to/HellsGate-0.8.8-beta-android-arm64.apk
```

O script confere o SHA-256 do APK de entrada. A saída e a chave local de teste ficam em
`out/pixel-test/`. Guarde a chave fora do Git e reutilize-a para atualizações locais.
Use `PIXEL_TEST_KEY` para indicar uma chave de teste existente. O APK de entrada, a
mídia do jogo, as chaves e os binários gerados devem ficar fora do Git.

### Testes da versão atual

```bash
(cd android && gradle testDebugUnitTest)
# Requer o módulo Python unicorn.
python3 android/tests/check_render_sizes.py out/pixel-test/HellsGate-Pixel-0.8.8-test13-arm64.apk
```

Os testes Java usam Robolectric. As verificações opcionais usam `PIXEL_STANDALONE_XEX`,
`PIXEL_TU_ZIP`, `PIXEL_TEST5_LOG` e `PIXEL_TEST11_LOG` apontando para arquivos locais. O teste ARM64
executa a função de dimensão do próprio APK em memória simulada, com o logger desativado.
Confere os registradores e as quatro dimensões gravadas nos buffers, inclusive o caminho
nativo sem parâmetro. A validação de estabilidade e FPS depende de uma partida com a GPU real.

## Histórico de experimentos nativos

As seções dos Testes 5 a 9 descrevem o comportamento das respectivas versões anteriores.

### Teste 9

A configuração de 540p continua assíncrona. Nas demais resoluções a opção inicial
**Compatibilidade** desliga a criação assíncrona de pipelines e os compiladores de fundo.
A pré-compilação pode demorar mais e efeitos inéditos podem gerar pausas.
Confira `PIXEL Vulkan pipeline workers=0` e `async=false` no log.

Mantenha a resolução, taxa e driver usados na falha. Repita a mesma cena em duas partidas
e exporte os dois diagnósticos. Se o erro persistir, em **Desempenho → Compilação**,
com um driver Turnip importado, selecione **Turnip · Sysmem**. Esse modo pede
`TU_DEBUG=sysmem` no lugar das opções manuais durante a partida. O registro da variável
não comprova que o driver aplicou o modo. A alternativa pode elevar a largura de banda
e o consumo. Cada resolução guarda sua escolha. A opção **Assíncrona** restaura a
política de compilação do Teste 8. Nenhuma delas muda a resolução.

### Teste 8

Em 1280 × 720, o modo padrão usa passes clássicos Vulkan com cache separado.
O controle **Voltar à renderização dinâmica em 720p** permite repetir o teste anterior.
Escolher novamente um perfil redefine esse controle. As demais resoluções mantêm os
modos anteriores. O registro PIXEL Vulkan render_path informa o caminho efetivo do primeiro
passe da emulação. A dimensão first_target pode ser a de uma superfície intermediária.
Para confirmar a resolução de saída do jogo, consulte front nas amostras PIXEL guest.

Para testar o erro de envio do Teste 7, mantenha o mesmo driver, selecione 720p em
Comparar resolução e repita o trecho que falhou. Exporte o ZIP após a partida.
O novo caminho requer validação física.

### Teste 7

Use **Desempenho → Comparar resolução**. A sessão mantém a resolução escolhida inclusive
após falha. Em 630p e 720p o plugin aguarda a última submissão do quadro anterior antes
de abrir outro quadro do jogo. O anel de recursos mantém três posições. Essa espera pode
reduzir a taxa de quadros. O log do plugin registra `PIXEL Vulkan serial_frames=1`.
Os caches HD são separados por resolução, identificação local do driver e modo de renderização.
A primeira execução de cada combinação pode compilar shaders. Os caches de 540p e os saves
são preservados. A perda do dispositivo Vulkan aparece no resumo mesmo quando o driver
emite o código em uma linha separada.

Para validar, abra cada resolução duas vezes, repita o mesmo trecho por cinco minutos e
exporte o diagnóstico antes de iniciar a próxima sessão. Confirme a resolução do buffer no
registro e verifique se ocorre perda do dispositivo ou distorção. A validação física está pendente.

### Teste 6

Em **Desempenho → Comparar resolução**, os três botões mantêm 30 FPS como meta,
filtro bilinear e duas threads Vulkan, com os experimentos desligados. O perfil Estável continua
em 960 × 540. Equilíbrio usa 1120 × 630 e HD direto usa 1280 × 720. Qualidade mantém
SGSR e três threads. Use o mesmo trecho, temperatura inicial e driver para comparar.
Selecione **Usar diagnóstico leve** em todas as rodadas. Exporte o ZIP antes de cada nova partida.

O resumo divide a soma dos quadros pela soma das durações das janelas completas. A segunda
média descarta somente a primeira janela. Os percentis são da última janela. A leitura percorre
o registro inteiro. O teste opcional PIXEL_TEST5_LOG usa o log de referência do Teste 5.

O runtime pula trechos sem monitoramento de escrita, sem mudar as permissões das páginas.
O SDL reserva 32 buffers de 6 KiB antes de iniciar e obtém ganho e parâmetros de mistura sob
o mesmo bloqueio. A reserva é de 192 KiB por driver. Isso não altera o código interno do jogo.

### Teste 5

O temporizador de VBlank ajusta a espera ao próximo pulso. A recuperação de páginas continua
ativa e registra as três primeiras ocorrências e depois uma a cada 128. Os controles
experimentais ficam desligados até a seleção manual.

Em **Diagnóstico**, use **Usar diagnóstico leve**. Em **Desempenho**, selecione Qualidade.
Compare o mesmo trecho de combate por 90 segundos após aquecer o cache, exportando o ZIP
antes de cada nova partida. Na segunda rodada ative apenas **VBlank a 60 Hz com meta de 30 FPS**.
Isso altera os pulsos internos mantendo o modo de vídeo de 30 Hz. Desative se a velocidade
ou o som mudar. A preferência de tela do Android é independente.

Cada janela PIXEL pacing indica quantos quadros aguardaram um pulso, quantas esperas expiraram,
quantas trocas atravessaram pelo menos dois pulsos e os tempos médios de espera e de IssueSwap
em microssegundos por quadro. Com pulsos a 60 Hz, dois pulsos por quadro a 30 FPS são normais.
O tempo em IssueSwap inclui trabalho da CPU e não mede isoladamente a GPU.

Teste separadamente a saída estéreo e o agrupamento de envios Vulkan. O primeiro altera
a mistura de saída do SDL, sem alterar o processamento interno do jogo. O segundo evita o envio
automático no fim de cada buffer primário e pode aumentar latência. Selecionar o perfil outra vez
restaura os padrões. Os testes opcionais usam PIXEL_STANDALONE_XEX e PIXEL_TU_ZIP apontando
para arquivos locais.

## Experimental native builds

These instructions cover the earlier patched runtime and its benchmarks. Use a separate
SDK checkout for this work. A full native build needs CMake 3.25+, Ninja and NDK r28c.
Set `ANDROID_NDK_HOME` and run from the repository root.

```bash
sdk=thirdparty/rexglue-sdk
git clone --branch v0.10.0 --depth 1 https://github.com/rexglue/rexglue-sdk.git "$sdk"
git -C "$sdk" submodule update --init --depth 1 --jobs 4 -- \
  thirdparty/{cli11,libmspack,FFmpeg,tomlplusplus,simde,xxHash,spdlog,fmt,utfcpp,imgui,sdl3,vulkan-headers,vulkan-memory-allocator,spirv-headers,spirv-tools,glslang,o1heap,inja}
for patch in rexglue-sdk-v0.10.0 rexglue-sdk-android rexglue-sdk-pixel-android rexglue-sdk-pixel-pacing rexglue-sdk-pixel-efficiency rexglue-sdk-pixel-hd rexglue-sdk-pixel-render-log; do
  git -C "$sdk" apply "$PWD/patches/sdk/$patch.patch"
done
```

### Tests of the experimental patches

```bash
mkdir -p out
g++ -O2 -std=c++20 -Ithirdparty/rexglue-sdk/include android/tests/pixel_gpu_test.cpp -o out/pixel-gpu-test
out/pixel-gpu-test
# Python dependencies for the NEON check are unicorn and pyelftools.
python3 android/tests/check_arm.py
python3 android/tests/check_efficiency.py
g++ -O3 -march=native -std=c++20 -Ithirdparty/rexglue-sdk/include android/tests/pixel_bench.cpp -o out/pixel-bench
out/pixel-bench
(cd android && gradle testDebugUnitTest)
```

The launcher tests use Robolectric with synthetic files. The C++ tests compare packed constants
and vertex fetch masks to scalar references. The NEON test executes ARM64 code with an unmapped
guard page. The microbenchmark compares CPU time per 64-bit constant mask. Dense and grouped
masks improved on the development x86-64 host. Sparse inputs showed overhead in the nanosecond
range. Neither the benchmark nor virtual Android tests establish hardware FPS or temperature.

## Full build with regenerated game code

1. Prepare the patched SDK as above. Use a separate host build of the SDK for code generation.
2. Build the host (Linux) SDK and run codegen with your own game files, as in the main README.
   The game must be the title-update image: put `default.xexp` (TU2) next to `default.xex`
   before codegen. Then run `patches/generated/apply_generated_patches.py` and
   `patches/generated/drop_out_of_range_mappings.py`.
3. Cross-compile with NDK r28c:
   `-DCMAKE_TOOLCHAIN_FILE=<ndk>/build/cmake/android.toolchain.cmake -DANDROID_ABI=arm64-v8a
   -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared -DDANTESINFERNO_NATIVE_RENDERER=OFF
   -DDANTESINFERNO_BUILD_LAUNCHER=OFF -DDANTESINFERNO_FIDELITYFX=OFF -DREXGLUE_ENABLE_TRACY=OFF
   -DREXGLUE_HOST_CLI=<host rexglue>`
   and build the `dantes_inferno`, `rexgpu-xenos`, `main_hook`, `file_redirect_hook` and
   `hook_impl` targets (the last three are libadrenotools' hook libraries, under
   `thirdparty/libadrenotools/src/hook/` in the build folder).
4. Build the diagnostics helper:
   `<ndk>/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang -shared -fPIC -O1
   -o <dir>/arm64-v8a/libcrashlog.so android/crashlog/crashlog.c -llog -ldl`.
5. Put `libmain.so`, `librexruntime.so`, `librexgpu-xenos.so`, `libSDL3.so`, `libc++_shared.so`
   `libmain_hook.so`, `libfile_redirect_hook.so`, `libhook_impl.so` (and `libcrashlog.so`) in
   `<dir>/arm64-v8a/`, then in `android/` run
   `gradle assembleDebug -PnativeLibs=<dir> -PsdlJava=<SDL>/android-project/app/src/main/java`.


## Créditos

O projeto deriva de [Hell’s Gate](https://github.com/florinp93/hells-gate-recomp) de florinp93.
Usa ReXGlue, Xenos, SDL3 e libadrenotools. A fonte Cinzel foi distribuída com a
[licença OFL](app/src/main/assets/OFL.txt). A ilustração da tela inicial é gerada em Canvas
e não exige texturas do jogo.
