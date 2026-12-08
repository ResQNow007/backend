package postgres

import (
	"context"
	"errors"
	"fmt"
	"time"

	"notification-service/internal/domain/entity"
	derr "notification-service/internal/domain/errors"

	"gorm.io/gorm"
)

type TemplateRepository struct {
	db *gorm.DB
}

func NewTemplateRepository(db *gorm.DB) entity.TemplateRepository {
	return &TemplateRepository{
		db: db,
	}
}

func (r *TemplateRepository) FindByTypeAndLocale(
	ctx context.Context,
	templateType string,
	locale string,
) (*entity.NotificationTemplate, error) {
	if locale == "" {
		locale = "fr"
	}

	template, err := r.findActiveTemplate(ctx, templateType, locale)
	if err == nil {
		return template, nil
	}

	if errors.Is(err, derr.ErrTemplateNotFound) && locale != "en" {
		fallback, fallbackErr := r.findActiveTemplate(ctx, templateType, "en")
		if fallbackErr == nil {
			return fallback, nil
		}
	}

	return nil, err
}

func (r *TemplateRepository) findActiveTemplate(
	ctx context.Context,
	templateType string,
	locale string,
) (*entity.NotificationTemplate, error) {
	var template entity.NotificationTemplate

	err := r.db.WithContext(ctx).
		Where("type = ? AND locale = ? AND is_active = ?", templateType, locale, true).
		Order("version DESC").
		First(&template).Error

	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, derr.ErrTemplateNotFound
	}
	if err != nil {
		return nil, fmt.Errorf("failed to find notification template: %w", err)
	}

	return &template, nil
}

func (r *TemplateRepository) Upsert(
	ctx context.Context,
	template *entity.NotificationTemplate,
) error {
	if template == nil {
		return errors.New("notification template cannot be nil")
	}

	if template.Version == 0 {
		template.Version = 1
	}

	now := time.Now().UTC()

	var existing entity.NotificationTemplate
	err := r.db.WithContext(ctx).
		Where("type = ? AND locale = ? AND version = ?", template.Type, template.Locale, template.Version).
		First(&existing).Error

	switch {
	case err == nil:
		existing.TitleTemplate = template.TitleTemplate
		existing.BodyTemplate = template.BodyTemplate
		existing.IsActive = template.IsActive
		existing.UpdatedAt = now

		if err := r.db.WithContext(ctx).Save(&existing).Error; err != nil {
			return fmt.Errorf("failed to update notification template: %w", err)
		}

		*template = existing
		return nil

	case errors.Is(err, gorm.ErrRecordNotFound):
		// Template does not exist.

	default:
		return fmt.Errorf("failed to find notification template: %w", err)
	}

	template.CreatedAt = now
	template.UpdatedAt = now

	if err := r.db.WithContext(ctx).Create(template).Error; err != nil {
		return fmt.Errorf("failed to create notification template: %w", err)
	}

	return nil
}

// SeedDefaultTemplates inserts the default ResQNow notification templates.
func (r *TemplateRepository) SeedDefaultTemplates(ctx context.Context) error {
	defaults := []entity.NotificationTemplate{
		{
			Type:          "incident.created",
			Locale:        "fr",
			TitleTemplate: "Alerte SOS enregistrée",
			BodyTemplate:  "Votre alerte d'urgence a bien été transmise. Recherche de secouristes en cours.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.created",
			Locale:        "en",
			TitleTemplate: "SOS Alert Created",
			BodyTemplate:  "Your emergency alert has been received. Searching for nearby responders.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.nearby",
			Locale:        "fr",
			TitleTemplate: "Urgence à proximité !",
			BodyTemplate:  "Un nouvel incident SOS nécessite une intervention près de vous ({{description}}).",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.nearby",
			Locale:        "en",
			TitleTemplate: "Nearby Emergency!",
			BodyTemplate:  "A new SOS incident needs assistance near you ({{description}}).",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.cancelled",
			Locale:        "fr",
			TitleTemplate: "Incident annulé",
			BodyTemplate:  "L'alerte d'urgence {{incident_id}} a été annulée.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.cancelled",
			Locale:        "en",
			TitleTemplate: "Incident Cancelled",
			BodyTemplate:  "Emergency alert {{incident_id}} has been cancelled.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.resolved",
			Locale:        "fr",
			TitleTemplate: "Incident résolu",
			BodyTemplate:  "L'intervention pour votre signalement d'urgence est terminée.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "incident.resolved",
			Locale:        "en",
			TitleTemplate: "Incident Resolved",
			BodyTemplate:  "Your emergency incident has been marked as resolved.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.accepted",
			Locale:        "fr",
			TitleTemplate: "Secouriste assigné",
			BodyTemplate:  "{{responder_name}} a accepté votre demande et se prépare à intervenir.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.accepted",
			Locale:        "en",
			TitleTemplate: "Responder Assigned",
			BodyTemplate:  "{{responder_name}} accepted your emergency request.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.en_route",
			Locale:        "fr",
			TitleTemplate: "Secouriste en route",
			BodyTemplate:  "Votre secouriste est en route vers votre position.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.en_route",
			Locale:        "en",
			TitleTemplate: "Responder En Route",
			BodyTemplate:  "Your responder is on the way to your location.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.arrived",
			Locale:        "fr",
			TitleTemplate: "Secouriste arrivé",
			BodyTemplate:  "Le secouriste est arrivé sur les lieux de l'incident.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.arrived",
			Locale:        "en",
			TitleTemplate: "Responder Arrived",
			BodyTemplate:  "The responder has arrived at the incident location.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.withdrawn",
			Locale:        "fr",
			TitleTemplate: "Désistement d'un secouriste",
			BodyTemplate:  "Un secouriste s'est retiré de l'intervention. Recherche de renforts en cours.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "responder.withdrawn",
			Locale:        "en",
			TitleTemplate: "Responder Withdrawn",
			BodyTemplate:  "A responder withdrew from the incident. Searching for backup.",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "system.alert",
			Locale:        "fr",
			TitleTemplate: "{{title}}",
			BodyTemplate:  "{{message}}",
			IsActive:      true,
			Version:       1,
		},
		{
			Type:          "system.alert",
			Locale:        "en",
			TitleTemplate: "{{title}}",
			BodyTemplate:  "{{message}}",
			IsActive:      true,
			Version:       1,
		},
	}

	for i := range defaults {
		if err := r.Upsert(ctx, &defaults[i]); err != nil {
			return fmt.Errorf(
				"failed to seed template %s/%s/v%d: %w",
				defaults[i].Type,
				defaults[i].Locale,
				defaults[i].Version,
				err,
			)
		}
	}

	return nil
}
