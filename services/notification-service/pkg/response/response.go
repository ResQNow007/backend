package response

import (
	"github.com/gin-gonic/gin"
)

// Response représente une réponse HTTP standard
type Response struct {
	Success bool        `json:"success"`
	Action  string      `json:"action"`
	Message string      `json:"message,omitempty"`
	Data    interface{} `json:"data,omitempty"`
}

// AuthProviderMismatchData contient le provider existant
type AuthProviderMismatchData struct {
	ExistingProvider string `json:"existing_provider"`
}

/*
OK(c, "success", user)              // struct
OK(c, "success", []User{})          // slice
OK(c, "success", gin.H{"id": 1})    // map
OK(c, "success", "hello")           // string
*/
// Success envoie une réponse réussie
func Success(c *gin.Context, statusCode int, status string, message string, data interface{}) {
	c.JSON(statusCode, Response{
		Success: true,
		Action:  status,
		Message: message,
		Data:    data,
	})
}

// Error envoie une réponse d'erreur
func Error(c *gin.Context, statusCode int, status string, message string) {
	c.JSON(statusCode, Response{
		Success: false,
		Action:  status,
		Message: message,
	})
}

// Created envoie une réponse de création réussie
func Created(c *gin.Context, status string, data interface{}) {
	Success(c, 201, status, "Ressource créée avec succès", data)
}

// OK envoie une réponse OK
func OK(c *gin.Context, status string, data interface{}) {
	Success(c, 200, status, "Succès", data)
}

// BadRequest envoie une erreur 400
func BadRequest(c *gin.Context, status string, message string) {
	Error(c, 400, status, message)
}

// NotFound envoie une erreur 404
func NotFound(c *gin.Context, status string, message string) {
	Error(c, 404, status, message)
}

// InternalServerError envoie une erreur 500
func InternalServerError(c *gin.Context, status string, message string) {
	Error(c, 500, status, message)
}

// ErrorWithData envoie une erreur avec des données supplémentaires
func ErrorWithData(c *gin.Context, statusCode int, status string, message string, data interface{}) {
	c.JSON(statusCode, Response{
		Success: false,
		Action:  status,
		Message: message,
		Data:    data,
	})
}

// AuthProviderMismatch envoie une erreur de mismatch de provider (409)
func AuthProviderMismatch(c *gin.Context, existingProvider string) {
	ErrorWithData(c, 409, "AUTH_PROVIDER_MISMATCH", "cet email est déjà associé à une autre méthode d'authentification", AuthProviderMismatchData{
		ExistingProvider: existingProvider,
	})
}
