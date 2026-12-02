# Jade : Agents

## Agent et LLM

---

Jade Agent-Oriented Programming Course Materials

To allow an agent to use a LLM to interact with the user, one good way is to use OLLAMA.

1. Download [ollama](https://ollama.com/) from the main page
2. Choose a LLM to download on your computer (ex. ``ollama pull yourModel``) 
   - *list of models :* [Ollama Models](https://ollama.com/search)*
   - choose a little one (+-4b) to store on your disk (the free "cloud" models of Ollama are no longer reliable, see below to use an online API instead)
3. Start ollama as a server ``ollama serve``

---

## Utiliser un LLM en ligne (Gemini, Mistral) au lieu d'Ollama

Si votre machine est trop juste pour faire tourner un modèle local, l'agent peut interroger directement un LLM en ligne. 
Il vous faut pour une **clé d'API** qui identifie votre compte.
Certaines sont gratuites et des tokens sont offerts, d'autres sont gratuites avec tokens payants, et d'autres sont payantes.

La classe [CloudLLMTools](internationalCuisine/tools/CloudLLMTools.java) vous permet de vous connecter à toute API  *« compatible OpenAI »*.
Gemini et Mistral par exemple proposent tous les deux ce format.

Gemini propose une clé gratuite avec des tokens gratuits pour certains modèles, Mistral propose une clé gratuite mais des tokens payant (en pay as you go, ou en abonnement).

| | Gemini (Google) | Mistral |
|---|---|---|
| Gratuit ? | **Oui**, avec des limites de débit | **oui** pour la clé, **Non** pour les tokens |
| Où créer la clé | https://aistudio.google.com/apikey | https://console.mistral.ai/api-keys |
| URL de l'API | `https://generativelanguage.googleapis.com/v1beta/openai` | `https://api.mistral.ai/v1` |
| Variable d'environnement | `GEMINI_API_KEY` | `MISTRAL_API_KEY` |

> (!) **Une clé d'API est personnelle.**  
> Ne l'écrivez jamais dans le code, ne la poussez jamais sur GitHub, ne la partagez pas.  

### Gemini : clé gratuite (conseillé pour les TP)

1. Avec un compte Google, ouvrez https://aistudio.google.com/apikey et acceptez les conditions d'utilisation.
2. Pour un nouvel utilisateur, Google crée automatiquement un projet (Google Cloud) et une première clé.
   Sinon, cliquez sur **« Create API key »** et choisissez un projet.
   - si vous avez déjà des projets Google Cloud : *Dashboard → Projects → « Import projects »*, puis créez la clé dans ce projet.
   - si la clé apparaît comme *« Unrestricted »* : **« Add restrictions » → « Restrict to Gemini API only » → « Restrict key »**   
   (les clés non restreintes sont refusées).
3. Copiez la clé et rangez-la dans la variable `GEMINI_API_KEY` (`setx GEMINI_API_KEY "VOTRE CLE GEMINI"`).
4. Dans l'agent, choisissez de préférence un modèle **`flash`** ou **`flash-lite`** : ce sont ceux de l'offre gratuite.
   Les modèles « pro » sont souvent *« Not available »* en gratuit (erreur 429 ou 403).

**Limites de l'offre gratuite :**
- nombre de requêtes par minute et par jour limité, **par projet** (pas par clé) ; le compteur journalier repart à minuit, heure du Pacifique.
  Les valeurs à jour sont sur https://aistudio.google.com/rate-limit. En cas d'erreur **429**, attendez un peu.
- en gratuit, **vos questions peuvent être utilisées par Google pour améliorer ses produits** : n'envoyez rien de personnel ou de confidentiel.

Inutile de passer en payant sur Gemùini ou Mistral ou autre pour les TPs, mais c'est possible.


### Utiliser Mistral dans l'agent 

`CloudLLMTools` ne fournit qu'un raccourci pour Gemini ;  
pour Mistral, il suffit de lui donner l'URL et la clé, par exemple dans `AgentLLM.setup()` :
```java
ollama = new CloudLLMTools("https://api.mistral.ai/v1", System.getenv("MISTRAL_API_KEY"));
```

**Ranger la clé dans une variable d'environnement**
(`setx MISTRAL_API_KEY "VOTRE CLE MISTRAL"`).

---

Sous **macOS / Linux** : ajouter à la fin de `~/.zshrc` ou `~/.bashrc` :
```bash
export GEMINI_API_KEY="votre_cle"
```

---
**Redémarrez IntelliJ** (et les terminaux) après avoir créé la variable, sinon le programme ne la voit pas.  
Autre solution, limitée à un projet : *Run → Edit Configurations… → Environment variables* : `GEMINI_API_KEY=votre_cle`
(attention alors à ne pas versionner le dossier `.idea/workspace.xml`).

L'agent [AgentLLM](internationalCuisine/agents/AgentLLM.java) utilise Gemini si `GEMINI_API_KEY` est définie, et Ollama en local sinon.

---

## International Cuisine

You can try the agent [AgentLLM](https://github.com/EmmanuelADAM/jade/blob/english/ollama/internationalCuisine/agents/AgentLLM.java) that make a connection to your llm via ollama to chat..
  - choose the model you want try
  - choose the city where you plan to have a diner
  - the discussion will be about going to a restaurant (in french for the moment) 
     - the BlaBla agent will ask to a weather API about the weather (see Meteo class)
       - it informs about the weather nature (very cold, cold, temperate, hot, very hot) and the temperature
     - the season is also get from the date and the city
  - blabla agent get the question of the user (like "what can cook for the diner ?"
  - the first execution is always long (depending on the llm and the computer) due to the loading of the llm
   
**For Meteo**: 
   - Use [OpenWeatherMap API](https://openweathermap.org/api)
   - create our own key (free access with limitations) here : [Get API Key](https://home.openweathermap.org/users/sign_up)
   - and replace the key in the Meteo class

---

## LLM votes

A Borda vote is done between agent that use their own personality to mak a choice, via a LLM, among a list of restaurant.  

See  [ollamaVotes](https://github.com/EmmanuelADAM/jade/tree/english/ollama/ollamaVotes) and launch [LanceurVote](https://github.com/EmmanuelADAM/jade/blob/english/ollama/ollamaVotes/launch/LanceurVote.java)

---

## Agent LLM outillé (tool calling)

Le LLM ne se contente plus de répondre : il **décide d'appeler des outils** (date, météo, calendrier scolaire de la zone B...)
via un petit protocole JSON ; l'agent exécute les outils et lui renvoie les résultats jusqu'à la réponse finale.
C'est le principe du *function calling* et de MCP, en version minimale et entièrement visible.

See [toolAgent](toolAgent/readme.md) and launch [AgentOutille](toolAgent/agents/AgentOutille.java)

---
