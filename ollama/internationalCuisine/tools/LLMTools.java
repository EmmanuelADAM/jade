package ollama.internationalCuisine.tools;

import java.util.function.Consumer;

/**
 * ce que l'agent attend d'un fournisseur de modèles LLM,
 * qu'il soit local (Ollama) ou en ligne (Mistral, Gemini...)
 */
public interface LLMTools {
    /**
     * @return les noms des modèles disponibles
     */
    String[] listModels() throws Exception;

    /**
     * chat avec historique, la réponse étant reçue morceau par morceau (streaming)
     *
     * @param model            le nom du modèle LLM à utiliser
     * @param systemPrompt     le prompt système (instructions pour le modèle)
     * @param userMessage      le message utilisateur actuel
     * @param previousMessages un tableau de messages précédents (alternance personne/assistant), peut être null
     * @param onChunk          appelé à chaque morceau de réponse reçu (ex. pour l'afficher), peut être null
     * @return la réponse complète
     */
    String chatWithHistory(String model, String systemPrompt,
                           String userMessage, String[] previousMessages,
                           Consumer<String> onChunk) throws Exception;
}
