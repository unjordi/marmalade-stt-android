# Estado del fork (unjordi/marmalade-stt-android)

Fork personal de [maxwhipw/marmalade-stt-android](https://github.com/maxwhipw/marmalade-stt-android). `main` sigue al autor (`upstream`); `develop` lleva lo nuestro, hoy sobre la 1.3.1.

## Lo nuestro en `develop`
- **Parakeet nunca escribe en cirílico o griego:** parche `0020-nemo-greedy-latin-script-only.patch` al decodificador NeMo greedy de sherpa-onnx (Parakeet Ultra no admite fijar idioma). Relacionado: issue #37 del autor.
- **Quitar puntos suspensivos:** interruptor en Limpieza de texto, encendido por defecto, en cualquier idioma, para el texto final y el parcial (`TextProcConfig.removeEllipses`). No toca fragmentos, reemplazos ni lo ya escrito.
- **El botón de borrar deja un espacio** antes del cursor, salvo que lo que sigue ya traiga el suyo (`WordDelete.length(before, keepSpace)`).
- **Tecla Enter en el panel de dictado** y separación entre borrar y terminar (PR #5); en un renglón de 452 dp o más el Enter va al final, después de terminar (PR #9).
- **Vocabulario propio** (PR #6, #7): Ajustes → Voz → "Own vocabulary", apagado de fábrica y solo para Parakeet Ultra. Encendido, el motor decodifica por haz (`modified_beam_search`) con palabras preferidas que salen del diccionario personal de Android y de una lista importada (una palabra o frase por línea). Las palabras se trocean en la app igual que el modelo (BPE por orden de fusión, solo con `tokens.txt`: `PieceTokenizer`), porque el troceador de sherpa difiere del modelo en una de cada tres palabras; parche 0021 de sherpa (palabras ya troceadas, `modeling_unit` "pieces", y el veto de griego y cirílico en el decodificador de haz). Ver el punto 5 de Pendiente: en uso real no convenció.

## Pendiente
1. **Veto de alfabetos configurable** (decidido, sin construir): en vez de ir fijo, el motor recibe una opción "alfabetos permitidos" que la app llena desde su ajuste existente de idioma de reconocimiento (español + inglés → solo latino; ruso o griego → sin veto), sin perilla nueva. Cruza Kotlin → JNI → decodificador, con pruebas. Presentable al autor como respuesta al #37.
2. **Alternativa a nivel modelo, por comparar con la anterior:** editar el `joiner.onnx` de Parakeet Ultra con un sesgo fijo muy negativo en los tokens griegos y cirílicos, y ofrecerlo como motor aparte del catálogo. Sin reentrenar. Falta abrir el joiner y confirmar dónde salen los logits de los tokens; pide hospedar el archivo (el catálogo verifica sha256).
3. **Mayúscula tras una pausa:** al quitar los puntos suspensivos, si el modelo puso mayúscula después de la pausa queda a media frase ("No sé Tal vez").
4. **Edición mientras se dicta** (en espera): el autor ya trae el botón de borrar palabra; mover el cursor sin cerrar el dictado no está pedido en sus issues (#46, #51 y #29 piden otras cosas). Si se construye, son botones, no comandos de voz.
5. **Vocabulario propio por sesgo al modelo: descartado en uso real.** Medido con un banco instrumentado (rama local `exp/banco-vocabulario`, sin integrar) y usado un día en un teléfono: con preferencia 3 corrige parte de los nombres, pero escribe nombres de la lista en silencios y respiraciones, el haz pierde acentos en habla normal ("qué" por "que") y las palabras que el modelo oye muy distinto no salen con ningún valor; con 5 o más inventa nombres dentro de las frases. El banco con voz sintética y habla de corrido no vio lo de los silencios: cualquier medición futura va con grabaciones reales, con pausas. El camino vigente para nombres y palabras propias es el diccionario de sustituciones que la app ya trae (reglas `incorrecto -> correcto`). El interruptor "Own vocabulary" sigue en `develop`, apagado de fábrica; falta decidir si se retira.
6. **Proponer al autor** lo que le sirva a todos (el interruptor de puntos suspensivos, el espacio al borrar, el veto configurable), revisando antes sus reglas de contribución.

## Pruebas
- `./gradlew :textproc:test :app:testFdroidDebugUnitTest`.
- `EngineCardStateTest` ("the engine in use and the recommended one always get a card") falla en máquinas que no están en inglés, también con el código del autor: toma `Locale.getDefault()`. Pasa con `JAVA_TOOL_OPTIONS="-Duser.language=en -Duser.country=US"`.
- En una corrida de la suite apareció una segunda falla que no se repitió y quedó sin identificar.
- `TranslationsTest` exige cada texto nuevo en los 21 idiomas; `LicenseCatalogTest` exige nombrar cada parche nativo en `NOTICE.md`.
- APK: `./gradlew -PabiFilters=arm64-v8a -PdebugIdSuffix=.imefix :app:assembleFdroidDebug` (JDK 21).

## Mantenimiento
- Traer el `main` del autor a `develop` con frecuencia. Al subir de versión, revisar primero si el autor ya arregló lo nuestro (la 1.3.x absorbió tres arreglos del teclado de voz que cargábamos).
- Los parches a sherpa-onnx se numeran después de los del autor; un parche que ya no aplica rompe la compilación.
