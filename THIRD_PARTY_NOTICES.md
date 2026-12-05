# Third-party engine

The app depends on Stockfish Multiplatform 0.1.0, which bundles Stockfish 18 and its NNUE networks. Stockfish and the wrapper are licensed under GNU GPL version 3. Source and license:

- https://github.com/Axl-Lvy/Stockfish-Multiplatform/tree/v0.1.0
- https://github.com/official-stockfish/Stockfish/tree/sf_18
- https://www.gnu.org/licenses/gpl-3.0.html

Redistributors must comply with the applicable GPL terms, including corresponding-source and license-notice requirements. The bundled engine is used for standard chess and Chess960; variants use the configured external engine or the app's Kotlin fallback.
