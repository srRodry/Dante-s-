# Hell’s Gate para Android · Pixel Code

Versão de teste 0.8.8-pixel.9, código 21. Android 10 ou superior, ARM64, Vulkan 1.1.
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

| Perfil | Resolução interna | Meta | Compilação padrão | Ampliação |
| --- | --- | --- | --- | --- |
| Estável, inicial | 960 × 540 | 30 FPS | 2 threads | Bilinear |
| Desempenho | 800 × 450 | 60 FPS | Síncrona | Bilinear |
| Qualidade | 1280 × 720 | 30 FPS | Síncrona | SGSR |
| Original | 1280 × 720 | 60 FPS | Síncrona | Bilinear |

Os nomes representam objetivos. A taxa observada depende da cena, do driver e do aparelho.
O perfil Original reproduz as configurações de vídeo da base usando o mesmo runtime modificado.
A escolha de um perfil desativa os ajustes experimentais. A seleção do driver é independente.
O modo de 30 FPS altera a simulação e pode tornar os menus mais lentos. A preferência de tela
a 60 Hz é uma sugestão ao Android em painéis que oferecem esse modo na mesma resolução.

Em **Desempenho** há ajustes manuais de 360p a 720p, proporção, nitidez SGSR, número de threads,
contador de FPS e driver. O SGSR 2 recebe histórico limitado, sem vetores de movimento ou
profundidade. Use apenas pacotes de driver confiáveis. É possível alternar entre o driver
importado e o do sistema sem apagar a biblioteca. O jogo roda no processo privado `:game`.
Ao encerrar a atividade, o processo de jogo termina para reinicializar SDL e o carregador
Vulkan na próxima partida. O launcher permanece em um processo separado.

## Teste 9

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

## Teste 8

Em 1280 × 720, o modo padrão usa passes clássicos Vulkan com cache separado.
O controle **Voltar à renderização dinâmica em 720p** permite repetir o teste anterior.
Escolher novamente um perfil redefine esse controle. As demais resoluções mantêm os
modos anteriores. O registro PIXEL Vulkan render_path informa o caminho efetivo do primeiro
passe da emulação. A dimensão first_target pode ser a de uma superfície intermediária.
Para confirmar a resolução de saída do jogo, consulte front nas amostras PIXEL guest.

Para testar o erro de envio do Teste 7, mantenha o mesmo driver, selecione 720p em
Comparar resolução e repita o trecho que falhou. Exporte o ZIP após a partida.
O novo caminho requer validação física.

## Teste 7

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

## Teste 6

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

## Teste 5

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

## Medição

**Diagnóstico → Exportar diagnóstico ZIP** grava o resumo, o log atual do SDK quando disponível
e o registro Android da sessão se ele continuar em Downloads. Nenhum arquivo de jogo, cache ou
save é incluído. Os logs podem revelar identificadores de hardware e caminhos locais.
O logcat e a análise por thread só são ativados pela opção de diagnóstico.

O plugin registra `PIXEL guest` no ponto de troca de quadros. Cada linha resume uma janela
de pelo menos cinco segundos, com FPS do jogo, resolução do buffer, pior intervalo, P95, P99
e quantidade de intervalos acima de 50 ms. Os percentis são arredondados para cima em
milissegundos e saturam em 1000 ms. O máximo conserva a duração integral. Não representam
leituras do painel. Pausas, carregamentos e compilações também entram na medição.
`PIXEL Vulkan pipeline workers` informa quantas threads foram criadas. O perfil e o driver
solicitado estão no log Android. Confira a carga real ou o retorno ao sistema no log do SDK.

### Protocolo para comparar desempenho

- Faça uma passagem de aquecimento de cache e depois repita o mesmo trecho de combate por dez
  minutos. Use o mesmo driver e o mesmo estado térmico inicial. Desligue os dois diagnósticos
  avançados e mantenha brilho e modo de energia constantes.
- Para isolar o efeito da resolução, compare 720p e 540p com a mesma meta e a mesma quantidade
  de threads. Para avaliar as mudanças nativas, compare a base pública e o perfil Original.
- Exporte um ZIP por rodada. Compare janelas dos dois minutos finais com as dos dois primeiros,
  incluindo P95, P99, intervalos acima de 50 ms, interrupções de áudio e estado térmico.
  Observe sombras, transparências, vídeos e sincronização do áudio. A tela inicial não é benchmark.

## Build the test APK on Linux

Requirements include JDK 21, Python 3, CMake 3.25+, Ninja, Android SDK platform 35, build tools
35.0.0 and NDK r28c. Set `ANDROID_HOME` and `ANDROID_NDK_HOME`. Run from the repository root.
The first block prepares a **fresh** SDK checkout. For an existing checkout, apply only missing
patches in the listed order.

```bash
sdk=thirdparty/rexglue-sdk
git clone --branch v0.10.0 --depth 1 https://github.com/rexglue/rexglue-sdk.git "$sdk"
git -C "$sdk" submodule update --init --depth 1 --jobs 4 -- \
  thirdparty/{cli11,libmspack,FFmpeg,tomlplusplus,simde,xxHash,spdlog,fmt,utfcpp,imgui,sdl3,vulkan-headers,vulkan-memory-allocator,spirv-headers,spirv-tools,glslang,o1heap,inja}
for patch in rexglue-sdk-v0.10.0 rexglue-sdk-android rexglue-sdk-pixel-android rexglue-sdk-pixel-pacing rexglue-sdk-pixel-efficiency rexglue-sdk-pixel-hd rexglue-sdk-pixel-render-log; do
  git -C "$sdk" apply "$PWD/patches/sdk/$patch.patch"
done
```

Use the [upstream ARM64 0.8.8-beta package](https://github.com/florinp93/hells-gate-recomp/releases/tag/v0.8.8-beta)
as input. The build verifies its SHA-256, keeps the original `libmain.so`, shared C++ runtime
and three driver hook libraries, and rebuilds the SDK runtime, Xenos/Vulkan, SDL3, diagnostics
helper and Java launcher. The unchanged main library still has the old 2 ms FPS sampler.
Only a fresh game code generation and full build below remove that sampler. The newer event
measurements in the GPU plugin work in both builds.

```bash
bash android/build-pixel.sh /path/to/HellsGate-0.8.8-beta-android-arm64.apk
```

The signed test APK and its local development key are written under `out/pixel-test/`.
Keep the test key private and reuse it for local updates. Do not use it for production.
No game files, SDK checkout, signing key or APK belongs in Git.

## Tests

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
