package errors

import "errors"

// Erreurs communes avec messages clairs pour le client
var (
	// ErrInternalServer représente une erreur serveur interne
	ErrInternalServer = errors.New("erreur interne du serveur")

	// ErrValidation représente une erreur de validation
	ErrValidation = errors.New("données invalides")

	// ErrDatabaseConnection représente une erreur de connexion à la BD
	ErrDatabaseConnection = errors.New("erreur de connexion à la base de données")

	// ErrNetwork représente une erreur réseau
	ErrNetwork = errors.New("erreur réseau")

	ErrUnauthorized = errors.New("non autorisé")
	ErrForbidden    = errors.New("accès refusé")
	ErrInvalidID    = errors.New("identifiant invalide")
	ErrInvalidDate  = errors.New("date invalide")
)
