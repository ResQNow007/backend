package queue

import (
	"context"
	derr "notification-service/internal/domain/errors"
	"sync"
	"sync/atomic"
)

type JobQueue interface {
	Enqueue(ctx context.Context, job DeliveryJob) error
	Jobs() <-chan DeliveryJob
	Size() int
	Capacity() int
	Close()
}

type DeliveryQueue struct {
	jobs   chan DeliveryJob
	size   int
	closed atomic.Bool
	mu     sync.Mutex
}

func NewDeliveryQueue(size int) *DeliveryQueue {
	if size <= 0 {
		size = 1000
	}
	return &DeliveryQueue{
		jobs: make(chan DeliveryJob, size),
		size: size,
	}
}

func (q *DeliveryQueue) Enqueue(ctx context.Context, job DeliveryJob) error {
	if q.closed.Load() {
		return derr.ErrQueueClosed
	}

	select {
	case <-ctx.Done():
		return ctx.Err()
	case q.jobs <- job:
		return nil
	default:
		// Queue is full - try blocking with context timeout or return ErrQueueFull
		select {
		case <-ctx.Done():
			return ctx.Err()
		case q.jobs <- job:
			return nil
		}
	}
}

func (q *DeliveryQueue) Jobs() <-chan DeliveryJob {
	return q.jobs
}

func (q *DeliveryQueue) Size() int {
	return len(q.jobs)
}

func (q *DeliveryQueue) Capacity() int {
	return q.size
}

func (q *DeliveryQueue) Close() {
	q.mu.Lock()
	defer q.mu.Unlock()

	if !q.closed.Swap(true) {
		close(q.jobs)
	}
}
