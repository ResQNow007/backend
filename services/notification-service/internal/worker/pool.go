package worker

import (
	"context"
	"notification-service/configs"
	"notification-service/internal/application"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/push"
	"notification-service/internal/queue"
	"sync"
)

type Pool struct {
	count        int
	queue        queue.JobQueue
	deviceRepo   entity.DeviceRepository
	router       *push.ProviderRouter
	retryService *application.RetryService
	retryCfg     configs.RetryConfig
	wg           sync.WaitGroup
	cancel       context.CancelFunc
}

func NewPool(
	count int,
	q queue.JobQueue,
	deviceRepo entity.DeviceRepository,
	router *push.ProviderRouter,
	retryService *application.RetryService,
	retryCfg configs.RetryConfig,
) *Pool {
	if count <= 0 {
		count = 10
	}
	return &Pool{
		count:        count,
		queue:        q,
		deviceRepo:   deviceRepo,
		router:       router,
		retryService: retryService,
		retryCfg:     retryCfg,
	}
}

func (p *Pool) Start(ctx context.Context) {
	ctx, cancel := context.WithCancel(ctx)
	p.cancel = cancel

	for i := 0; i < p.count; i++ {
		p.wg.Add(1)
		w := NewWorker(
			i+1,
			p.deviceRepo,
			p.router,
			p.retryService,
			p.retryCfg,
		)

		go func(worker *Worker) {
			defer p.wg.Done()
			for {
				select {
				case <-ctx.Done():
					return
				case job, ok := <-p.queue.Jobs():
					if !ok {
						return
					}
					_ = worker.Process(ctx, job)
				}
			}
		}(w)
	}
}

func (p *Pool) Stop() {
	if p.cancel != nil {
		p.cancel()
	}
	p.wg.Wait()
}
