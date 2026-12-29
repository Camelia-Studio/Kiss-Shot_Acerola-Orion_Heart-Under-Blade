# Suivi de la bêta publique

Le bot est déjà public : la période actuelle sert de bêta (elle remplace la bêta fermée prévue par le ticket #33).
L'ouverture officielle du lien d'installation attend le bilan ci-dessous.

## Avant d'inviter des serveurs

- [ ] Site déployé avec cette version (routes `/api/servers/{id}/erase` et `/api/servers/retention`), puis bot.
- [ ] `SERVER_DATA_RETENTION_DAYS` vérifié en production.
- [ ] Sur un serveur de test : accueil bilingue, changement de langue depuis le backoffice, `/privacy`, `/config delete-data`.
- [ ] Sur le même serveur : audit d'un changement de pseudo et bannissement par rôle, juste après un redémarrage du bot
      (ils dépendent du chargement des membres).
- [ ] Enregistrement vocal : arrêt automatique et envoi du fichier.

## Pendant la bêta

À relever pour chaque retour, avec l'identifiant du serveur (`[guild=…]` dans les journaux) :

| Sujet | Où regarder |
| --- | --- |
| Erreurs | journaux `ERROR` et `WARN` |
| Permissions | `/config status`, modules suspendus |
| Plafonds atteints | messages « file pleine », « trop d'enregistrements », log « Aperçu ignoré » |
| Pannes de l'API | log « API indisponible » |
| Support | demandes sur le serveur Discord de Camélia Studio |

## Ouverture officielle

- [ ] Aucun problème bloquant ouvert.
- [ ] Plafonds ajustés d'après l'usage réel.
- [ ] Guides et page de confidentialité relus.
- [ ] Lien d'installation publié et mention « bêta » retirée du site et du README.
