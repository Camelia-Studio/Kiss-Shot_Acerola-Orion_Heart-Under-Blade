# Traductions

| Fichier | Contenu |
| --- | --- |
| `messages_<langue>.properties` | réponses du bot, dans la langue du serveur (`ServerLocales.text`) |
| `commands_<langue>.properties` | descriptions et choix des commandes, dans la langue de chaque utilisateur |

Le français des commandes reste écrit dans leur classe : il n'y a pas de `commands_fr`.

Les paramètres suivent `String.format` (`%s`, `%d`) ; un `%` littéral s'écrit `%%` dans un texte qui en reçoit.

Pour ajouter une langue : une valeur dans `ServerLocale`, puis un fichier `messages_` et un fichier `commands_`.
L'API doit aussi accepter son code. Les tests signalent les clés et les paramètres manquants.
