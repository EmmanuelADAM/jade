package ollama.ctfAgents.llm;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Client pour l'API Gemini de Google (modèle distant), repris du TD toolAgent.
 * Inutile de l'utiliser directement : {@link ClientLLM} s'en sert tout seul dès que le nom du modèle
 * commence par "gemini" (choix dans la liste de la fenêtre du Capitaine, argument du lanceur, -Dollama.modele=...).
 * C'est une sous-classe de {@link ClientLLM} qui redéfinit uniquement {@link #discuter(List, String)}.
 * <p>
 * Les actions restent LOCALES : Gemini ne reçoit que leur catalogue (dans le prompt système)
 * et les résultats renvoyés par les agents ; il répond par un JSON {"type":"appel_outil", ...}
 * et c'est le Capitaine, sur votre machine, qui exécute l'action (messages ACL aux autres agents). Exactement comme avec Ollama.
 * <p>
 * Ce qui change par rapport à Ollama :
 * <ul>
 *     <li>adresse : {@code .../v1beta/models/<modele>:generateContent}, clé dans l'en-tête {@code x-goog-api-key}</li>
 *     <li>le message "system" va dans {@code systemInstruction} ; le rôle "assistant" s'appelle "model"</li>
 *     <li>le texte est dans {@code parts: [{"text": ...}]}</li>
 *     <li>la sortie structurée s'impose par {@code generationConfig.responseJsonSchema}</li>
 * </ul>
 * Clé : variable d'environnement {@code GEMINI_API_KEY} (ou {@code -Dgemini.cle=...}),
 * à créer sur https://aistudio.google.com/apikey . Modèle réglable par {@code -Dgemini.modele=...}.
 * <p>
 * ATTENTION : les énoncés des défis et les résultats des agents sont envoyés aux serveurs de Google.
 */
public class ClientGemini extends ClientLLM {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static final String URL_API = "https://generativelanguage.googleapis.com/v1beta/models/";

    /** clé d'API Gemini */
    private final String cle;
    /** vrai si l'API a refusé le schéma : on se contente alors de demander du JSON (le prompt décrit le format) */
    private boolean sansSchema = false;
    /**
     * réglages essayés pour limiter la "réflexion" du modèle, qui rend chaque étape beaucoup plus lente
     * (Gemini 3 : thinkingLevel ; Gemini 2.5 : thinkingBudget ; sinon rien). Le premier accepté par l'API est gardé.
     */
    private static final String[] REFLEXION = {"{\"thinkingLevel\":\"low\"}", "{\"thinkingBudget\":0}", null};
    /** indice du réglage de réflexion utilisé */
    private int reflexion = 0;

    /** modèle et clé lus dans -Dgemini.modele / -Dgemini.cle ou la variable d'environnement GEMINI_API_KEY */
    public ClientGemini() {
        this(System.getProperty("gemini.modele", "gemini-flash-lite-latest"),
                System.getProperty("gemini.cle", System.getenv("GEMINI_API_KEY")));
    }

    public ClientGemini(String modele, String cle) {
        super(URL_API, modele);
        if (cle == null || cle.isBlank())
            throw new IllegalStateException("clé Gemini absente : définir la variable d'environnement GEMINI_API_KEY ou -Dgemini.cle=...");
        this.cle = cle;
    }

    /**
     * envoie tout le dialogue à Gemini et retourne sa réponse, déjà transformée en objet JSON
     * (même contrat que {@link ClientLLM#discuter(List, String)})
     */
    @Override
    public JSONObject discuter(List<JSONObject> messages, String schema) throws IOException, InterruptedException {
        schema = adapterSchema(schema);
        HttpResponse<String> reponse = envoyer(messages, sansSchema ? null : schema);
        // requête refusée (400) : réglage de réflexion inconnu de ce modèle, puis schéma refusé -> on simplifie et on réessaie
        while (reponse.statusCode() == 400 && (REFLEXION[reflexion] != null || !sansSchema)) {
            if (REFLEXION[reflexion] != null) reflexion++;
            else sansSchema = true; // certains modèles/versions n'acceptent pas ce schéma : on réessaie en "JSON libre"
            reponse = envoyer(messages, sansSchema ? null : schema);
        }
        if (reponse.statusCode() != 200)
            throw new IOException("Gemini a répondu " + reponse.statusCode() + " : " + reponse.body());

        JSONObject corps = new JSONObject(reponse.body());
        JSONArray candidats = corps.optJSONArray("candidates");
        if (candidats == null || candidats.isEmpty())
            throw new IOException("Gemini n'a renvoyé aucune réponse : " + corps.optJSONObject("promptFeedback"));

        // le texte peut être découpé en plusieurs "parts" ; on ignore les éventuelles parts de réflexion
        StringBuilder texte = new StringBuilder();
        JSONArray parts = candidats.getJSONObject(0).optJSONObject("content", new JSONObject())
                .optJSONArray("parts", new JSONArray());
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.getJSONObject(i);
            if (!part.optBoolean("thought")) texte.append(part.optString("text"));
        }
        JSONObject decision = new JSONObject(extraireJson(texte.toString()));
        // les arguments arrivent sous forme de texte (voir adapterSchema) : on les remet en objet JSON
        if (decision.opt("arguments") instanceof String args) {
            try {
                decision.put("arguments", args.isBlank() ? new JSONObject() : new JSONObject(args));
            } catch (Exception e) {
                decision.put("arguments", new JSONObject()); // illisible : l'outil signalera les paramètres manquants
            }
        }
        return decision;
    }

    /**
     * Avec un schéma, Gemini ne produit QUE les champs déclarés : un {@code "arguments": {"type": "object"}}
     * sans propriétés donne donc toujours {@code "arguments": {}} (et le LLM tourne en rond, faute de paramètres).
     * Ollama, lui, accepte n'importe quel contenu dans cet objet.
     * On demande donc à Gemini les arguments sous forme de TEXTE contenant l'objet JSON, que l'on relit ensuite.
     */
    static String adapterSchema(String schema) {
        if (schema == null) return null;
        return schema.replaceFirst("\"arguments\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"object\"\\s*}",
                java.util.regex.Matcher.quoteReplacement("\"arguments\": {\"type\": \"string\", "
                        + "\"description\": \"paramètres de l'outil : un objet JSON écrit en texte, ex. {\\\"service\\\": \\\"decodeur\\\"} ; {} si aucun\"}"));
    }

    /** construit la requête au format Gemini et l'envoie */
    private HttpResponse<String> envoyer(List<JSONObject> messages, String schema) throws IOException, InterruptedException {
        HttpResponse<String> reponse = envoyerUneFois(messages, schema);
        // 503 (modèle surchargé) ou 429 (quota par minute de l'offre gratuite) : on patiente et on réessaie (3 fois au plus)
        // un défi demande souvent 5 à 10 appels de suite : avec l'offre gratuite, le quota par minute est vite atteint
        for (int essai = 1; essai <= 3 && (reponse.statusCode() == 503 || reponse.statusCode() == 429); essai++) {
            Thread.sleep((reponse.statusCode() == 429 ? 10_000L : 2000L) * essai);
            reponse = envoyerUneFois(messages, schema);
        }
        return reponse;
    }

    private HttpResponse<String> envoyerUneFois(List<JSONObject> messages, String schema) throws IOException, InterruptedException {
        StringBuilder systeme = new StringBuilder();
        JSONArray contents = new JSONArray();
        for (JSONObject m : messages) {
            String role = m.getString("role");
            String contenu = m.getString("content");
            if ("system".equals(role)) {
                systeme.append(contenu).append('\n');
                continue;
            }
            String roleGemini = "assistant".equals(role) ? "model" : "user";
            JSONObject dernier = contents.isEmpty() ? null : contents.getJSONObject(contents.length() - 1);
            if (dernier != null && dernier.getString("role").equals(roleGemini))
                // deux messages de suite du même rôle (ex. résultat d'outil + consigne) : regroupés dans un seul tour
                dernier.getJSONArray("parts").put(new JSONObject().put("text", contenu));
            else
                contents.put(new JSONObject().put("role", roleGemini)
                        .put("parts", new JSONArray().put(new JSONObject().put("text", contenu))));
        }

        JSONObject generation = new JSONObject()
                .put("temperature", 0)
                .put("responseMimeType", "application/json");
        if (schema != null) generation.put("responseJsonSchema", "__SCHEMA__");
        if (REFLEXION[reflexion] != null) generation.put("thinkingConfig", new JSONObject(REFLEXION[reflexion]));

        JSONObject corps = new JSONObject()
                .put("contents", contents)
                .put("generationConfig", generation);
        if (!systeme.isEmpty())
            corps.put("systemInstruction", new JSONObject()
                    .put("parts", new JSONArray().put(new JSONObject().put("text", systeme.toString()))));

        String texteCorps = corps.toString();
        if (schema != null) texteCorps = texteCorps.replace("\"__SCHEMA__\"", schema); // garde l'ordre des champs

        HttpRequest requete = HttpRequest.newBuilder(URI.create(URL_API + getModele() + ":generateContent"))
                .timeout(Duration.ofMinutes(2))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", cle)
                .POST(HttpRequest.BodyPublishers.ofString(texteCorps))
                .build();
        return HTTP.send(requete, HttpResponse.BodyHandlers.ofString());
    }
}
