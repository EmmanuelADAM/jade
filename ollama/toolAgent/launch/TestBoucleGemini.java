package ollama.toolAgent.launch;

import ollama.toolAgent.llm.BoucleAgentique;
import ollama.toolAgent.llm.ClientGemini;
import ollama.toolAgent.outils.BoiteAOutils;
import ollama.toolAgent.outils.OutilDate;
import ollama.toolAgent.outils.OutilVacances;

/**
 * Même test que {@link TestBoucleAgentique}, mais avec un modèle DISTANT (Gemini) au lieu d'Ollama.
 * Seule la ligne qui crée le client LLM change : la boucle et les outils (locaux) sont identiques.
 * <p>
 * Pré-requis : variable d'environnement GEMINI_API_KEY (clé gratuite sur https://aistudio.google.com/apikey).
 * Lancement : java -Dgemini.modele=gemini-flash-latest ollama.toolAgent.launch.TestBoucleGemini "ma question"
 */
public class TestBoucleGemini {
    public static void main(String[] args) throws Exception {
        BoiteAOutils outils = new BoiteAOutils()
                .ajouter(new OutilDate())
                .ajouter(new OutilVacances());

        BoucleAgentique boucle = new BoucleAgentique(new ClientGemini(), outils);
        System.out.println("client llm trouvé : " + boucle.getLlm().getModele());
        boucle.setContexte("l'utilisateur se trouve à Valenciennes.");

        String[] questions = args.length > 0 ? args : new String[]{
                "Bonjour, qui es-tu ?",
                "Quand sont les prochaines vacances scolaires ?",
                "Et dans combien de jours commencent-elles ?",
        };
        for (String q : questions) {
            System.out.println("\n>>> " + q);
            System.out.println("<<< " + boucle.resoudre(q));
        }
    }
}
