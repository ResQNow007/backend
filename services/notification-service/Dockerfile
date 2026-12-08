# ============================================
# Build stage
# ============================================
FROM golang:1.26-alpine AS builder

WORKDIR /app

RUN apk add --no-cache git

COPY go.mod go.sum ./
RUN go mod download

COPY . .

RUN CGO_ENABLED=0 GOOS=linux \
    go build \
    -ldflags="-w -s" \
    -o /app/notification-service \
    ./cmd/server

# ============================================
# Runtime stage
# ============================================
FROM alpine:3.22

WORKDIR /app

RUN apk add --no-cache ca-certificates wget

COPY --from=builder /app/notification-service /app/notification-service
COPY --from=builder /app/configs/keys /app/configs/keys
COPY --from=builder /app/configs/firebase.json /app/configs/firebase.json

RUN addgroup -S resqnow && \
    adduser -S resqnow -G resqnow && \
    chown -R resqnow:resqnow /app

USER resqnow

EXPOSE 8084

HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD wget -q -O /dev/null http://localhost:8084/actuator/health || exit 1

ENTRYPOINT ["/app/notification-service"]
