package ollama.internationalCuisine.tools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Outils pour dialoguer avec des modèles LLM en ligne, via une API "compatible OpenAI".
 * <p>
 * Cette classe est l'équivalent "cloud" des outils Ollama locaux : elle implémente la même
 * interface {@link LLMTools}, ce qui permet aux agents de passer d'un LLM local à un LLM
 * en ligne sans changer leur code.
 * <p>
 * Le format "compatible OpenAI" définit deux points d'entrée utilisés ici :
 * <ul>
 *     <li><code>GET  {baseUrl}/models</code> : liste des modèles accessibles avec la clé ;</li>
 *     <li><code>POST {baseUrl}/chat/completions</code> : envoi d'une conversation, réponse du modèle.</li>
 * </ul>
 * Gemini propose ce format, avec une offre gratuite (limitée en débit) :
 * <ul>
 *     <li>Gemini : clé sur https://aistudio.google.com/apikey</li>
 * </ul>
 * La clé est lue dans une variable d'environnement (GEMINI_API_KEY),
 * pour ne jamais l'écrire dans le code (ni la pousser sur un GitHub).
 * <p>
 * Exemple d'utilisation :
 * <pre>{@code
 * LLMTools llm = CloudLLMTools.gemini();
 * String[] models = llm.listModels();
 * String answer = llm.chatWithHistory(models[0], "Tu es un chef cuisinier.",
 *                                     "Une recette de couscous ?", null,
 *                                     System.out::print);
 * }</pre>
 */
public class CloudLLMTools implements LLMTools {
    /**url de base de l'API de Gemini, dans sa version compatible OpenAI*/
    public static final String GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/openai";

    /**client http utilisé pour toutes les requêtes vers l'API (réutilisable, thread-safe)*/
    private final HttpClient httpClient;
    /**url de l'API (sans / final)*/
    private final String baseUrl;
    /**clé personnelle d'accès à l'API, envoyée dans l'en-tête "Authorization"*/
    private final String apiKey;

    /**
     * se connecte a l'API compatible OpenAI
     * @param baseUrl url de l'API compatible OpenAI (ex. {@link #GEMINI_URL})
     * @param apiKey  clé d'accès à l'API
     * @throws IllegalArgumentException si la clé est absente ou vide
     *         (typiquement : variable d'environnement non définie)
     */
    public CloudLLMTools(String baseUrl, String apiKey) {
        // on échoue tout de suite plutôt qu'au premier appel, avec un message clair
        if (apiKey == null || apiKey.isBlank())
            throw new IllegalArgumentException("clé d'API manquante pour " + baseUrl);
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        // délai max pour établir la connexion (pas pour recevoir la réponse complète)
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * fabrique un accès à Gemini
     * @return lien vers outils d'interaction avec Gemini, clé lue dans la variable d'environnement GEMINI_API_KEY
     * @throws IllegalArgumentException si la variable GEMINI_API_KEY n'est pas définie
     */
    public static CloudLLMTools gemini() {
        return new CloudLLMTools(GEMINI_URL, System.getenv("GEMINI_API_KEY"));
    }

    /**
     * interroge l'API (GET /models) pour connaître les modèles disponibles.
     * La réponse a la forme : <code>{"data": [{"id": "models/gemini-..."}, ...]}</code>
     * @return modèles accessibles avec la clé, sans ceux qui ne savent pas discuter
     * (embedding, modération, ocr, images, audio...)
     * @throws Exception en cas d'erreur réseau ou de réponse HTTP différente de 200
     */
    @Override
    public String[] listModels() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/models"))
                .header("Authorization", "Bearer " + apiKey)
                .GET()
                .build();
        // appel synchrone : le corps de la réponse est récupéré en une seule chaîne
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200)
            throw new RuntimeException("Erreur HTTP: " + response.statusCode() + " - " + response.body());

        // parcours du tableau "data" et récupération de l'identifiant de chaque modèle
        JSONArray data = new JSONObject(response.body()).getJSONArray("data");
        List<String> names = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            String id = data.getJSONObject(i).getString("id");
            if (id.startsWith("models/")) id = id.substring("models/".length()); // format de Gemini
            if (isChatModel(id)) names.add(id);
        }
        return names.toArray(new String[0]);
    }

    /**
     * filtre heuristique sur le nom : un modèle dont le nom contient un mot-clé
     * de modèle spécialisé (embedding, image, vidéo, audio...) est écarté.
     * @param  model nom d'un modele
     * @return vrai si on estime que c'est un modèle de chat (texte vers texte), faux sinon
     */
    public static boolean isChatModel(String model) {
        String m = model.toLowerCase();
        // mots-clés des modèles non conversationnels (imagen, veo = génération d'images/vidéos, aqa = questions/réponses sur documents...)
        for (String bad : new String[]{"embed", "moderation", "ocr", "imagen", "veo", "tts", "audio", "aqa", "transcribe"})
            if (m.contains(bad)) return false;
        return true;
    }

    /**
     * chat avec historique, en streaming : l'API envoie des lignes "data: {json}"
     * (Server-Sent Events), la dernière étant "data: [DONE]"
     * <p>
     * Chaque morceau a la forme :
     * <code>{"choices": [{"delta": {"content": "un bout de texte"}}]}</code>
     *
     * @param model            nom du modèle à utiliser (cf. {@link #listModels()})
     * @param systemPrompt     consignes générales données au modèle (peut être null ou vide)
     * @param userMessage      nouveau message de l'utilisateur
     * @param previousMessages historique, en alternance : question utilisateur, réponse du modèle,
     *                         question, réponse... (peut être null ; un dernier élément sans réponse est ignoré)
     * @param onChunk          fonction appelée à chaque morceau de texte reçu, pour l'afficher au fil de l'eau
     *                         (peut être null)
     * @return la réponse complète du modèle (concaténation de tous les morceaux)
     * @throws Exception en cas d'erreur réseau, de code HTTP différent de 200, ou d'erreur signalée dans le flux
     */
    @Override
    public String chatWithHistory(String model, String systemPrompt,
                                  String userMessage, String[] previousMessages,
                                  Consumer<String> onChunk) throws Exception {
        // --- construction de la conversation envoyée au modèle ---
        JSONArray messages = new JSONArray();
        // 1. consignes système, en tête de conversation
        if (systemPrompt != null && !systemPrompt.isEmpty())
            messages.put(message("system", systemPrompt));
        // 2. historique : les messages sont pris deux par deux (question, réponse)
        if (previousMessages != null) {
            for (int i = 0; i + 1 < previousMessages.length; i += 2) {
                messages.put(message("user", previousMessages[i]));
                messages.put(message("assistant", previousMessages[i + 1]));
            }
        }
        // 3. nouvelle question
        messages.put(message("user", userMessage));

        // corps de la requête : "stream": true demande une réponse envoyée morceau par morceau
        JSONObject jsonRequest = new JSONObject()
                .put("model", model)
                .put("stream", true)
                .put("messages", messages);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonRequest.toString()))
                .timeout(Duration.ofMinutes(5)) // une longue réponse peut prendre du temps
                .build();

        // ofLines() : le corps est lu ligne par ligne, au fur et à mesure de son arrivée
        HttpResponse<Stream<String>> response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() != 200) {
            // 401 : clé invalide ; 429 : trop de requêtes pour l'offre gratuite, attendre un peu
            throw new RuntimeException("Erreur HTTP: " + response.statusCode() + " - "
                    + response.body().collect(Collectors.joining("\n")));
        }

        // --- lecture du flux SSE ---
        StringBuilder fullResponse = new StringBuilder();
        // try-with-resources : le flux (et la connexion) est fermé même si on sort par break ou exception
        try (Stream<String> lines = response.body()) {
            for (String line : (Iterable<String>) lines::iterator) {
                if (!line.startsWith("data:")) continue; // lignes vides ou commentaires SSE
                String data = line.substring(5).trim(); // retire le préfixe "data:"
                if (data.equals("[DONE]")) break; // fin du flux
                JSONObject chunk = new JSONObject(data);
                // une erreur peut aussi arriver au milieu du flux, après un code 200
                if (chunk.has("error")) throw new RuntimeException("Erreur API: " + chunk.get("error"));
                // le texte se trouve dans choices[0].delta.content ; certains morceaux n'en ont pas
                // (premier morceau avec seulement le rôle, dernier avec la raison de fin...)
                JSONArray choices = chunk.optJSONArray("choices");
                if (choices == null || choices.isEmpty()) continue;
                JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                if (delta == null) continue;
                String content = delta.optString("content", "");
                if (content.isEmpty()) continue;
                // on garde le morceau pour la réponse finale et on le transmet tout de suite à l'appelant
                fullResponse.append(content);
                if (onChunk != null) onChunk.accept(content);
            }
        }
        return fullResponse.toString();
    }

    /**
     * construit un message du chat au format OpenAI : <code>{"role": ..., "content": ...}</code>
     * @param role    auteur du message : "system", "user" ou "assistant"
     * @param content texte du message
     * @return l'objet JSON du message
     */
    private static JSONObject message(String role, String content) {
        return new JSONObject().put("role", role).put("content", content);
    }
}
