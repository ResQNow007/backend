package request

type UpdatePreferences struct {
	IncidentUpdates  bool `json:"incident_updates"`
	DispatchAlerts   bool `json:"dispatch_alerts"`
	ResponderUpdates bool `json:"responder_updates"`
	SystemAlerts     bool `json:"system_alerts"`
}
