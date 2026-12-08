package application

import (
	"context"
	"fmt"
	"notification-service/internal/domain/entity"
	"regexp"
	"strings"
)

var placeholderRegex = regexp.MustCompile(`\{\{\s*([a-zA-Z0-9_]+)\s*\}\}`)

type TemplateService struct {
	templateRepo entity.TemplateRepository
}

func NewTemplateService(templateRepo entity.TemplateRepository) *TemplateService {
	return &TemplateService{templateRepo: templateRepo}
}

type RenderedNotification struct {
	Title string
	Body  string
}

func (s *TemplateService) Render(ctx context.Context, eventType, locale string, data map[string]any) (*RenderedNotification, error) {
	if s.templateRepo != nil {
		tmpl, err := s.templateRepo.FindByTypeAndLocale(ctx, eventType, locale)
		if err == nil && tmpl != nil {
			title := strings.TrimSpace(s.interpolate(tmpl.TitleTemplate, data))
			body := strings.TrimSpace(s.interpolate(tmpl.BodyTemplate, data))
			if title != "" || body != "" {
				return &RenderedNotification{
					Title: title,
					Body:  body,
				}, nil
			}
		}
	}

	// Fallback when no template exists in DB: use data.title / data.body / data.message if provided.
	title := stringFromData(data, "title")
	if title == "" {
		title = formatEventTitle(eventType)
	}

	body := stringFromData(data, "body")
	if body == "" {
		body = stringFromData(data, "message")
	}
	if body == "" {
		body = title
	}

	return &RenderedNotification{
		Title: title,
		Body:  body,
	}, nil
}

func (s *TemplateService) interpolate(templateStr string, data map[string]any) string {
	if templateStr == "" || len(data) == 0 {
		return templateStr
	}

	return placeholderRegex.ReplaceAllStringFunc(templateStr, func(match string) string {
		submatches := placeholderRegex.FindStringSubmatch(match)
		if len(submatches) < 2 {
			return match
		}
		key := submatches[1]
		if val, exists := data[key]; exists && val != nil {
			return fmt.Sprintf("%v", val)
		}
		return ""
	})
}

func stringFromData(data map[string]any, key string) string {
	if data == nil {
		return ""
	}
	val, ok := data[key]
	if !ok || val == nil {
		return ""
	}
	s := strings.TrimSpace(fmt.Sprintf("%v", val))
	return s
}

func formatEventTitle(eventType string) string {
	parts := strings.Fields(strings.ReplaceAll(eventType, ".", " "))
	for i, p := range parts {
		if len(p) > 0 {
			parts[i] = strings.ToUpper(p[:1]) + strings.ToLower(p[1:])
		}
	}
	return strings.Join(parts, " ")
}
