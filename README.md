# Stock boutique

Application web Spring Boot pour gérer le stock d’une petite boutique. Chaque compte possède son propre catalogue, ses alertes et son historique. Ajoutez des produits, réglez leur seuil d’alerte, puis enregistrez vos entrées et sorties. La recherche, les filtres et l’export CSV sont disponibles depuis l’inventaire.

## Démarrage sur votre ordinateur

Java 17 ou supérieur est requis. Si vous avez téléchargé le JAR, ouvrez un terminal dans son dossier.

```powershell
java -jar stock-boutique-1.3.0.jar
```

Ouvrez [http://127.0.0.1:8080](http://127.0.0.1:8080), cliquez sur **Créer un compte** et saisissez une adresse e-mail et un mot de passe d’au moins 8 caractères. Connectez-vous ensuite avec cette adresse et votre mot de passe. L’inventaire commence vide et le compte est conservé en base après redémarrage.

Si votre compte existait déjà, connectez-vous avec votre ancien identifiant, puis cliquez sur **Ajouter une adresse e-mail** dans le menu latéral. Confirmez votre mot de passe actuel pour enregistrer l’adresse. Vos produits et votre historique restent associés au même compte. L’application vérifie le format de l’adresse, sans envoyer de message de confirmation.

Le compte `admin` donne accès au stock précédemment créé avec les versions 1.0 et 1.1, ainsi qu’aux produits chargés par l’option `--app.demo=true`. Par défaut, un mot de passe temporaire pour ce compte s’affiche dans le terminal.

Pour conserver le même mot de passe entre deux démarrages, définissez `STOCK_ADMIN_PASSWORD` avant de lancer l’application. Il faut au moins 8 caractères et au plus 72 octets UTF-8. L’identifiant peut aussi être personnalisé avec `STOCK_ADMIN_USERNAME`.

```powershell
$env:STOCK_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Mot de passe administrateur' -AsSecureString)).Password
java -jar stock-boutique-1.3.0.jar
```

Arrêtez l’ancienne application avant de lancer la version 1.3. Faites une copie du dossier `data` pour H2 ou une sauvegarde PostgreSQL avant la première migration. Relancez le nouveau JAR depuis le même dossier pour réutiliser la base H2. Flyway rattache le stock des versions 1.0 et 1.1 au compte administrateur.

1. Cliquez sur **Nouveau produit** et renseignez le nom, la référence, la catégorie et le seuil.
2. Cliquez sur **Mouvement**, puis sélectionnez **Entrée** pour enregistrer les unités reçues.
3. Enregistrez une **Sortie** pour une vente. Une quantité supérieure au stock disponible est refusée.
4. Ouvrez **Historique** sur une ligne pour consulter les mouvements de ce produit.
5. Cliquez sur **Exporter le CSV** pour télécharger le catalogue du compte connecté.

Le serveur écoute uniquement sur l’adresse locale et ferme les sessions après 30 minutes d’inactivité. Deux comptes peuvent réutiliser la même référence produit dans leurs inventaires respectifs.

## Compiler et tester les sources

Depuis le dossier contenant `pom.xml`, avec Maven 3.6.3 ou supérieur.

```powershell
mvn clean verify
java -jar target/stock-boutique-1.3.0.jar
```

## Démarrer avec PostgreSQL

Démarrez le service Docker et lancez l’application avec le profil PostgreSQL.

```powershell
docker compose up -d --wait
java -jar target/stock-boutique-1.3.0.jar --spring.profiles.active=postgres
```

Le profil accepte `STOCK_DB_URL`, `STOCK_DB_USER` et `STOCK_DB_PASSWORD`. Si vous changez le mot de passe, fournissez la même valeur à Docker Compose et à l’application lors de l’initialisation de la base. Le volume Docker conserve les données PostgreSQL.

Les tests utilisent une base H2 en mémoire par défaut. Pour les exécuter sur PostgreSQL, créez d’abord une base dédiée aux tests, puis définissez `STOCK_TEST_DB_URL`, `STOCK_TEST_DB_USER` et `STOCK_TEST_DB_PASSWORD` avant `mvn test`. Les tests ajoutent des données à cette base.

## API JSON

L’API utilise la même session que l’interface. Un appel sans session reçoit `401` pour une lecture. Après connexion par le formulaire, conservez le cookie de session. Récupérez ensuite `headerName` et `token` via `GET /api/session` et envoyez le jeton dans cet en-tête pour les requêtes `POST` et `PUT`. Une écriture sans jeton valide reçoit `403`.

| Méthode | Route | Usage |
|---|---|---|
| GET | `/api/summary` | Totaux et alertes |
| GET | `/api/products?q=kraft&status=LOW&page=0&size=12` | Recherche et pagination. Les états sont `ALL`, `LOW` et `OUT`. |
| GET | `/api/products/{id}` | Fiche produit |
| GET | `/api/products/export` | Téléchargement CSV du catalogue du compte connecté |
| POST | `/api/products` | Création avec `sku`, `name`, `category`, `alertThreshold` |
| PUT | `/api/products/{id}` | Modification des mêmes champs |
| POST | `/api/products/{id}/movements` | Mouvement avec `direction` (`IN` ou `OUT`), `quantity` et `note` facultative |
| GET | `/api/movements?productId=1&page=0&size=12` | Historique. Omettez `productId` pour voir tous les mouvements. |

Une sortie renvoie `409 Conflict` si les unités disponibles ne suffisent pas. Une référence déjà utilisée renvoie également `409 Conflict`.

## Concurrence et performances

Une sortie utilise une seule mise à jour SQL conditionnelle. La base déduit la quantité uniquement si le produit dispose encore du stock nécessaire au moment de la mise à jour. Une contrainte SQL interdit les valeurs négatives. Le mouvement et la mise à jour du produit sont validés ensemble. Si l’enregistrement du mouvement échoue, le stock retrouve sa valeur précédente.

Le test de concurrence envoie 30 ventes HTTP pour un produit qui dispose de 10 unités. Il exige 10 réponses `201`, 20 réponses `409`, un stock final de zéro et exactement 10 sorties dans l’historique. Un autre test confirme que la mise à jour du stock est annulée en cas d’erreur lors de l’écriture de l’historique.

L’API limite les pages à 100 lignes et utilise un index pour l’historique par produit. Le test de concurrence vérifie la cohérence des données. Il ne mesure pas la capacité maximale du serveur.
