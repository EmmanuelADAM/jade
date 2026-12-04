package ollama.toolAgent.agents;

import jade.core.behaviours.OneShotBehaviour;
import jade.gui.GuiAgent;
import jade.gui.GuiEvent;
import ollama.internationalCuisine.gui.GuiOllamaAgent;
import ollama.toolAgent.llm.BoucleAgentique;
import ollama.toolAgent.llm.ClientGemini;
import ollama.toolAgent.outils.*;

/**
 * Variante de {@link AgentOutille} qui utilise un modèle DISTANT (Gemini) au lieu d'Ollama.
 * Les outils (date, météo, calendrier) restent exécutés LOCALEMENT par l'agent :
 * Gemini ne fait que décider quel outil appeler, et reçoit les résultats.
 * <p>
 * Pré-requis : variable d'environnement GEMINI_API_KEY (clé gratuite sur https://aistudio.google.com/apikey).
 */
public class AgentOutilleGemini extends GuiAgent {
    /** modèles proposés dans la fenêtre (à adapter selon les modèles disponibles pour votre clé) */
    private static final String[] MODELES = {"gemini-flash-lite-latest", "gemini-flash-latest" , "gemini-pro-latest"};

    private GuiOllamaAgent window;
    private BoucleAgentique boucle;
    private String ville = "Valenciennes";

    @Override
    protected void setup() {
        window = new GuiOllamaAgent(this);
        window.println("Bonjour ! Je suis " + getLocalName() + ", un agent qui laisse Gemini utiliser mes outils locaux.");

        BoiteAOutils outils = new BoiteAOutils()
                .ajouter(new OutilDate())
                .ajouter(new OutilMeteo())
                .ajouter(new OutilVacances());
        window.println("outils disponibles : " + outils.noms());

        ClientGemini llm;
        try {
            llm = new ClientGemini();
        } catch (IllegalStateException e) {
            window.println("erreur : " + e.getMessage());
            return;
        }
        window.setModels(MODELES, llm.getModele());
        window.println("modèle utilisé : " + llm.getModele() + " (distant)");

        boucle = new BoucleAgentique(llm, outils);
        boucle.setTrace(window::println);
        majContexte();
        window.setCity(ville);
        window.println("Posez une question (ex. \"quand sont les prochaines vacances ?\")");
    }

    private void majContexte() {
        boucle.setContexte("l'utilisateur se trouve à " + ville + ". Utilise cette ville si la question ne précise pas de lieu.");
    }

    private void poserQuestion(String question) {
        if (boucle == null || question == null || question.isBlank()) return;
        addBehaviour(new OneShotBehaviour(this) {
            public void action() {
                window.println("\n>>> " + question);
                window.startWaiting("Gemini réfléchit (" + boucle.getLlm().getModele() + ")...");
                try {
                    String reponse = boucle.resoudre(question);
                    window.stopWaiting();
                    window.print(reponse);
                    window.println("");
                    window.println("(appels réels à l'API météo depuis le lancement : " + OutilMeteo.getNbAppelsApi() + ")");
                    window.println("~".repeat(50));
                } catch (Exception e) {
                    window.stopWaiting();
                    window.println("erreur : " + e.getMessage());
                }
            }
        });
    }

    @Override
    protected void onGuiEvent(GuiEvent ev) {
        switch (ev.getType()) {
            case GuiOllamaAgent.SENDQUERY -> poserQuestion(window.lowTextArea.getText());
            case GuiOllamaAgent.CHANGEMODEL -> {
                if (boucle == null) return;
                boucle.getLlm().setModele((String) ev.getParameter(0));
                window.println("modèle utilisé : " + boucle.getLlm().getModele());
            }
            case GuiOllamaAgent.CHANGECITY -> {
                ville = (String) ev.getParameter(0);
                if (boucle != null) majContexte();
                window.println("ville de l'utilisateur : " + ville);
            }
            case GuiOllamaAgent.QUITCODE -> {
                window.dispose();
                doDelete();
                System.exit(0);
            }
        }
    }

    /** lance JADE et un agent outillé utilisant Gemini */
    public static void main(String[] args) {
        jade.Boot.main(new String[]{"-gui", "assistant:ollama.toolAgent.agents.AgentOutilleGemini"});
    }
}
