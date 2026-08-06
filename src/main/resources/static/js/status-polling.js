document.addEventListener('DOMContentLoaded', function () {
    // Per-chunk polling/bookkeeping
    const pollTimers = new Map(); // chunkId -> timeoutId
    const inFlightPolls = new Map(); // chunkId -> boolean
    const chunkButtons = new Map(); // chunkId -> HTMLElement
    const lastStepByChunk = new Map(); // chunkId -> last step string
    const stepLogsByChunk = new Map(); // chunkId -> array of steps (ordered)
    const stepSeenByChunk = new Map(); // chunkId -> Set of seen step strings
    console.log('=== DOM CONTENT LOADED - INITIALIZING JAVASCRIPT ===');
    console.log('Found process buttons:', document.querySelectorAll('.process-btn').length);
    // alert('JavaScript is working! Found ' + document.querySelectorAll('.process-btn').length + ' process buttons');

    // Add click handlers to all process buttons
    document.querySelectorAll('.process-btn').forEach(function (button) {
        console.log('Adding click handler to button:', button);
        button.addEventListener('click', function (e) {
            e.preventDefault();
            e.stopPropagation();
            console.log('Process button clicked!');

            // Get chunk ID
            const container = button.closest('.card-footer');
            const chunkId = container.querySelector('input[name="chunkId"]').value;
            console.log('Chunk ID:', chunkId);

            // Add data attribute and remember button for robust lookup
            button.setAttribute('data-chunk-id', chunkId);
            chunkButtons.set(chunkId, button);
            // Reset any previous polling state for this chunk
            if (pollTimers.has(chunkId)) {
                clearTimeout(pollTimers.get(chunkId));
                pollTimers.delete(chunkId);
            }
            inFlightPolls.set(chunkId, true);

            // Show status div
            let statusDiv = document.getElementById(`status-${chunkId}`);
            if (statusDiv) {
                statusDiv.style.display = 'block';
                console.log('Status div shown');

                // Update status elements
                const statusStep = statusDiv.querySelector('.status-step');
                const duration = statusDiv.querySelector('.duration');

                if (statusStep) statusStep.textContent = 'Starting processing...';
                if (duration) duration.textContent = '0s';

                ensureLogContainer(statusDiv, chunkId);
                resetLog(chunkId);
                renderStepLog(chunkId, ['Initializing Python environment...']);
            } else {
                console.log('Status div not found for chunk:', chunkId, '- creating dynamically');
                // Create status div dynamically if it doesn't exist
                statusDiv = createStatusDiv(chunkId);
                if (statusDiv) {
                    console.log('Dynamic status div created for chunk:', chunkId);
                    ensureLogContainer(statusDiv, chunkId);
                    resetLog(chunkId);
                    renderStepLog(chunkId, ['Initializing Python environment...']);
                }
            }

            // Update button - start rotating cogwheels
            console.log('Setting button to processing state with rotating cogwheels for chunk:', chunkId);
            button.disabled = true;
            button.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Processing...';
            button.classList.remove('btn-outline-primary');
            button.classList.add('btn-warning');
            console.log('Button updated to processing state for chunk:', chunkId);

            // No longer changing header badge to Imported

            // Reveal dynamic RDF action buttons (View RDF / Visualize)
            try {
                const dynamicRdf = document.getElementById(`dynamic-rdf-results-${chunkId}`);
                if (dynamicRdf) {
                    dynamicRdf.style.display = 'block';
                    console.log('Dynamic RDF action buttons shown for chunk:', chunkId);
                }
            } catch (e) {
                console.warn('Could not show dynamic RDF actions:', e);
            }

            // Start processing
            startProcessing(chunkId);
        });
    });

    // Processing functions
    function startProcessing(chunkId) {
        console.log('Starting processing for chunk:', chunkId);

        fetch(`/process-knowledge-chunk`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
            },
            body: `chunkId=${chunkId}`
        })
            .then(response => {
                console.log('Processing started, response status:', response.status);
                if (response.ok) {
                    // Start polling
                    pollStatus(chunkId);
                } else {
                    console.error('Failed to start processing');
                    resetButton(chunkId);
                }
            })
            .catch(error => {
                console.error('Error starting processing:', error);
                resetButton(chunkId);
            });
    }

    function pollStatus(chunkId) {
        console.log('Polling status for chunk:', chunkId);
        if (inFlightPolls.get(chunkId) === false) {
            console.log('Polling cancelled for chunk:', chunkId);
            return;
        }

        fetch(`/knowledge-chunk-status/${chunkId}`)
            .then(response => response.json())
            .then(data => {
                console.log('=== STATUS POLLING RESPONSE FOR CHUNK:', chunkId, '===');
                console.log('Status:', data.status);
                console.log('Current Step:', data.currentStep);
                console.log('Python Output:', data.pythonOutput);
                console.log('Duration:', data.duration);
                console.log('Full response:', data);
                console.log('Status comparison - data.status === "completed":', data.status === 'completed');
                console.log('Status comparison - data.status === "processing":', data.status === 'processing');

                const statusDiv = document.getElementById(`status-${chunkId}`);
                const button = chunkButtons.get(chunkId) || document.querySelector(`button[data-chunk-id="${chunkId}"]`);

                const statusValue = (data.status || '').toString().toLowerCase();
                const isCompleted = data.processed === true || statusValue === 'completed';
                const isProcessing = statusValue === 'processing' && !isCompleted;

                if (isProcessing) {
                    // Update status div
                    if (statusDiv) {
                        const statusStep = statusDiv.querySelector('.status-step');
                        const duration = statusDiv.querySelector('.duration');

                        if (statusStep) statusStep.textContent = data.currentStep || 'Processing...';
                        if (duration) duration.textContent = data.duration || '0s';

                        // Show full history of passed steps as a log
                        syncStepLogFromStatus(chunkId, data);
                    }

                    // Continue polling (debounced per chunk)
                    if (pollTimers.has(chunkId)) {
                        clearTimeout(pollTimers.get(chunkId));
                    }
                    const t = setTimeout(() => pollStatus(chunkId), 1000);
                    pollTimers.set(chunkId, t);

                } else if (isCompleted) {
                    console.log('=== PROCESSING COMPLETED FOR CHUNK:', chunkId, '===');
                    console.log('Status div found:', !!statusDiv);
                    console.log('Button found:', !!button);
                    
                    // Update status div to show completion message
                    if (statusDiv) {
                        console.log('Updating status div for completion');
                        
                        // Hide the spinner
                        const spinner = statusDiv.querySelector('.spinner-border');
                        if (spinner) {
                            spinner.style.display = 'none';
                        }
                        
                        // Change alert class from info to success
                        const alertDiv = statusDiv.querySelector('.alert');
                        if (alertDiv) {
                            alertDiv.classList.remove('alert-info');
                            alertDiv.classList.add('alert-success');
                        }
                        
                        const statusStep = statusDiv.querySelector('.status-step');
                        const duration = statusDiv.querySelector('.duration');

                        if (statusStep) {
                            statusStep.textContent = 'Processing completed successfully!';
                            console.log('Status step updated to:', statusStep.textContent);
                        }
                        if (duration) {
                            duration.textContent = data.duration || '0s';
                            console.log('Duration updated to:', duration.textContent);
                        }

                        // Render complete step history
                        syncStepLogFromStatus(chunkId, data);
                        
                        // Show the RDF results section
                        // Try multiple ways to find the element
                        let dynamicRdfResults = document.getElementById(`dynamic-rdf-results-${chunkId}`);
                        
                        if (!dynamicRdfResults) {
                            // Try finding by data attribute or within the card
                            const card = statusDiv.closest('.card');
                            if (card) {
                                // Try finding by partial ID match
                                dynamicRdfResults = card.querySelector(`[id*="dynamic-rdf-results"]`);
                                if (!dynamicRdfResults) {
                                    // Try finding by class
                                    dynamicRdfResults = card.querySelector('.rdf-results');
                                }
                            }
                        }
                        
                        if (dynamicRdfResults) {
                            dynamicRdfResults.style.display = 'block';
                            console.log('Dynamic RDF results section shown for chunk:', chunkId);
                            updateProcessingStats(dynamicRdfResults, data);
                            
                            // Ensure buttons are visible and have correct data attributes
                            const addToOntologyBtn = dynamicRdfResults.querySelector('.add-to-ontology-btn');
                            if (addToOntologyBtn) {
                                if (!addToOntologyBtn.getAttribute('data-chunk-id')) {
                                    addToOntologyBtn.setAttribute('data-chunk-id', chunkId);
                                }
                            }
                        } else {
                            console.warn('Dynamic RDF results section not found for chunk:', chunkId);
                            console.warn('Attempted ID:', `dynamic-rdf-results-${chunkId}`);
                        }
                    } else {
                        console.error('Status div not found for completion update');
                    }
                    
                    // Also try to show RDF results with a slight delay to ensure DOM is ready
                    // This ensures it works even if statusDiv structure is different
                    setTimeout(() => {
                        let dynamicRdfResults = document.getElementById(`dynamic-rdf-results-${chunkId}`);
                        if (!dynamicRdfResults) {
                            // Try finding within any card that contains the chunk ID
                            const cards = document.querySelectorAll('.card');
                            for (const card of cards) {
                                const statusDivInCard = card.querySelector(`[id*="status-${chunkId}"]`);
                                if (statusDivInCard) {
                                    dynamicRdfResults = card.querySelector(`[id*="dynamic-rdf-results"]`);
                                    if (dynamicRdfResults) break;
                                }
                            }
                        }
                        
                        if (dynamicRdfResults && dynamicRdfResults.style.display !== 'block') {
                            dynamicRdfResults.style.display = 'block';
                            console.log('RDF results section shown via timeout fallback for chunk:', chunkId);
                        }
                    }, 200);

                    // Update button - stop rotating cogwheels and show completion
                    if (button) {
                        console.log('Updating button to completed state for chunk:', chunkId);
                        console.log('Button current HTML:', button.innerHTML);
                        console.log('Button current classes:', button.className);
                        
                        button.disabled = true;
                        button.innerHTML = '<i class="fas fa-check me-1"></i>Processed';
                        button.classList.remove('btn-warning');
                        button.classList.add('btn-success');
                        
                        console.log('Button updated HTML:', button.innerHTML);
                        console.log('Button updated classes:', button.className);
                        console.log('Button updated successfully for chunk:', chunkId);
                    } else {
                        console.error('Button not found for chunk:', chunkId);
                    }

                    // Stop further polling for this chunk
                    inFlightPolls.set(chunkId, false);
                    if (pollTimers.has(chunkId)) {
                        clearTimeout(pollTimers.get(chunkId));
                        pollTimers.delete(chunkId);
                    }

                } else if (statusValue === 'error') {
                    // Show error
                    if (statusDiv) {
                        const statusStep = statusDiv.querySelector('.status-step');

                        if (statusStep) statusStep.textContent = 'Processing Failed';
                        syncStepLogFromStatus(chunkId, data);
                        if (!data.steps || data.steps.length === 0) {
                            appendStep(chunkId, `Error: ${data.pythonOutput || data.error || 'An error occurred'}`);
                        }
                    }

                    resetButton(chunkId);
                    inFlightPolls.set(chunkId, false);
                    if (pollTimers.has(chunkId)) {
                        clearTimeout(pollTimers.get(chunkId));
                        pollTimers.delete(chunkId);
                    }
                }
            })
            .catch(error => {
                console.error('Error polling status:', error);
                resetButton(chunkId);
                inFlightPolls.set(chunkId, false);
                if (pollTimers.has(chunkId)) {
                    clearTimeout(pollTimers.get(chunkId));
                    pollTimers.delete(chunkId);
                }
            });
    }

    function resetButton(chunkId) {
        const button = document.querySelector(`button[data-chunk-id="${chunkId}"]`);
        if (button) {
            button.disabled = false;
            button.innerHTML = '<i class="fas fa-cogs me-1"></i>Process';
            button.classList.remove('btn-warning');
            button.classList.add('btn-outline-primary');
        }
    }
    
    function createStatusDiv(chunkId) {
        console.log('Creating status div for chunk:', chunkId);
        
        // Find the card footer where the button is located
        const button = document.querySelector(`button[data-chunk-id="${chunkId}"]`);
        if (!button) {
            console.error('Button not found for chunk:', chunkId);
            return null;
        }
        
        const cardFooter = button.closest('.card-footer');
        if (!cardFooter) {
            console.error('Card footer not found for chunk:', chunkId);
            return null;
        }
        
        // Create status div
        const statusDiv = document.createElement('div');
        statusDiv.id = `status-${chunkId}`;
        statusDiv.className = 'processing-status mt-3';
        statusDiv.style.display = 'block';
        statusDiv.setAttribute('data-chunk-id', chunkId);
        
        statusDiv.innerHTML = `
            <div class="alert alert-info mb-2">
                <div class="d-flex align-items-center mb-2">
                    <div class="spinner-border spinner-border-sm me-2" role="status">
                        <span class="visually-hidden">Processing...</span>
                    </div>
                    <div class="flex-grow-1">
                        <div class="fw-bold status-step">Starting processing...</div>
                        <div class="small text-muted status-duration">Duration: <span class="duration">0s</span></div>
                    </div>
                </div>
                <div class="status-log">
                    <div class="fw-bold small mb-1">Processing log</div>
                    <ul class="list-unstyled small mb-0 status-log-list"></ul>
                </div>
            </div>
        `;
        
        // Insert the status div after the card footer
        cardFooter.parentNode.insertBefore(statusDiv, cardFooter.nextSibling);
        
        console.log('Status div created and inserted for chunk:', chunkId);
        return statusDiv;
    }

    function ensureLogContainer(statusDiv, chunkId) {
        let log = statusDiv.querySelector('.status-log-list') || statusDiv.querySelector('.status-log ul');
        if (!log) {
            const alertDiv = statusDiv.querySelector('.alert') || statusDiv;
            const wrapper = document.createElement('div');
            wrapper.className = 'status-log';
            wrapper.innerHTML = '<div class="fw-bold small mb-1">Processing log</div><ul class="list-unstyled small mb-0 status-log-list"></ul>';
            alertDiv.appendChild(wrapper);
            log = wrapper.querySelector('ul');
        }
        const wrapper = log.closest('.status-log');
        if (wrapper) {
            wrapper.style.maxHeight = '220px';
            wrapper.style.overflowY = 'auto';
            wrapper.style.background = 'rgba(255,255,255,0.55)';
            wrapper.style.borderRadius = '0.375rem';
            wrapper.style.padding = '0.5rem 0.75rem';
            wrapper.style.marginTop = '0.5rem';
        }
        if (!stepLogsByChunk.has(chunkId)) {
            stepLogsByChunk.set(chunkId, []);
        }
        return log;
    }

    function resetLog(chunkId) {
        stepLogsByChunk.set(chunkId, []);
        stepSeenByChunk.set(chunkId, new Set());
        lastStepByChunk.delete(chunkId);
        const statusDiv = document.getElementById(`status-${chunkId}`);
        if (statusDiv) {
            const log = statusDiv.querySelector('.status-log-list') || statusDiv.querySelector('.status-log ul');
            if (log) {
                log.innerHTML = '';
            }
        }
    }

    function syncStepLogFromStatus(chunkId, data) {
        const steps = Array.isArray(data.steps) ? data.steps.slice() : [];
        if (data.currentStep && (steps.length === 0 || steps[steps.length - 1] !== data.currentStep)) {
            steps.push(data.currentStep);
        }
        if (data.pythonOutput) {
            extractStatusLines(data.pythonOutput).forEach(msg => {
                if (!steps.includes(msg)) {
                    steps.push(msg);
                }
            });
        }
        renderStepLog(chunkId, steps);
    }

    function renderStepLog(chunkId, steps) {
        const statusDiv = document.getElementById(`status-${chunkId}`);
        if (!statusDiv) return;
        const log = ensureLogContainer(statusDiv, chunkId);
        const normalized = (steps || []).filter(Boolean);
        stepLogsByChunk.set(chunkId, normalized);
        stepSeenByChunk.set(chunkId, new Set(normalized));
        if (normalized.length > 0) {
            lastStepByChunk.set(chunkId, normalized[normalized.length - 1]);
        }

        log.innerHTML = '';
        normalized.forEach((step, index) => {
            const li = document.createElement('li');
            li.className = 'd-flex align-items-start mb-1';
            const isLatest = index === normalized.length - 1;
            li.innerHTML = `
                <i class="fas ${isLatest ? 'fa-spinner fa-spin text-primary' : 'fa-check text-success'} me-2 mt-1"></i>
                <span class="${isLatest ? 'fw-semibold' : 'text-muted'}">${escapeHtml(step)}</span>
            `;
            // After completion, stop spinning the last icon
            if (statusDiv.querySelector('.spinner-border')?.style.display === 'none' ||
                statusDiv.querySelector('.alert-success')) {
                const icon = li.querySelector('i');
                if (icon) {
                    icon.className = 'fas fa-check text-success me-2 mt-1';
                }
                const text = li.querySelector('span');
                if (text) {
                    text.className = 'text-muted';
                }
            }
            log.appendChild(li);
        });

        const parent = log.closest('.status-log');
        if (parent) {
            parent.scrollTop = parent.scrollHeight;
        }
    }

    function appendStep(chunkId, step) {
        if (!step) return;
        const steps = stepLogsByChunk.get(chunkId) || [];
        if (steps.length === 0 || steps[steps.length - 1] !== step) {
            steps.push(step);
        }
        renderStepLog(chunkId, steps);
    }

    function extractStatusLines(pythonOutput) {
        const messages = [];
        try {
            const lines = pythonOutput.split(/\r?\n/);
            for (const line of lines) {
                const idx = line.indexOf('STATUS: ');
                if (idx >= 0) {
                    const msg = line.substring(idx + 8).trim();
                    if (msg) messages.push(msg);
                }
            }
        } catch (e) {
            console.warn('Failed to parse STATUS lines:', e);
        }
        return messages;
    }

    function escapeHtml(value) {
        return String(value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function updateProcessingStats(container, data) {
        if (!container || !data) return;

        const conceptCount = data.conceptCount;
        const relationCount = data.relationCount;
        const tripleCount = data.tripleCount;
        const hasStats = conceptCount != null || relationCount != null || tripleCount != null;
        if (!hasStats) return;

        let statsDiv = container.querySelector('.processing-stats');
        if (!statsDiv) {
            const alertDiv = container.querySelector('.alert') || container;
            statsDiv = document.createElement('div');
            statsDiv.className = 'processing-stats mb-2';
            statsDiv.innerHTML = `
                <span class="badge bg-primary me-1">
                    <i class="fas fa-cube me-1"></i>
                    <span class="concept-count">0</span> concepts
                </span>
                <span class="badge bg-secondary me-1">
                    <i class="fas fa-link me-1"></i>
                    <span class="relation-count">0</span> relations
                </span>
                <span class="badge bg-dark">
                    <i class="fas fa-list me-1"></i>
                    <span class="triple-count">0</span> triples
                </span>
            `;
            const actions = alertDiv.querySelector('.d-flex.gap-2');
            if (actions) {
                alertDiv.insertBefore(statsDiv, actions);
            } else {
                alertDiv.appendChild(statsDiv);
            }
        }

        const conceptEl = statsDiv.querySelector('.concept-count');
        const relationEl = statsDiv.querySelector('.relation-count');
        const tripleEl = statsDiv.querySelector('.triple-count');
        if (conceptEl) conceptEl.textContent = conceptCount != null ? conceptCount : 0;
        if (relationEl) relationEl.textContent = relationCount != null ? relationCount : 0;
        if (tripleEl) tripleEl.textContent = tripleCount != null ? tripleCount : 0;
        statsDiv.style.display = 'block';
    }

    // RDF View and Visualization functions
    function initializeRdfButtons() {
        console.log('Initializing RDF buttons...');
        
        // Add click handlers for View RDF buttons
        document.querySelectorAll('.view-rdf-btn').forEach(function(button) {
            button.addEventListener('click', function(e) {
                e.preventDefault();
                e.stopPropagation();
                
                const chunkId = this.getAttribute('data-chunk-id');
                const chunkTitle = this.getAttribute('data-chunk-title');
                console.log('View RDF clicked for chunk:', chunkId, 'Title:', chunkTitle);
                
                viewRdfContent(chunkId, chunkTitle);
            });
        });
        
        // Add click handlers for Visualize RDF buttons
        document.querySelectorAll('.visualize-rdf-btn').forEach(function(button) {
            button.addEventListener('click', function(e) {
                e.preventDefault();
                e.stopPropagation();
                
                const chunkId = this.getAttribute('data-chunk-id');
                const chunkTitle = this.getAttribute('data-chunk-title');
                console.log('Visualize RDF clicked for chunk:', chunkId, 'Title:', chunkTitle);
                
                visualizeRdfContent(chunkId, chunkTitle);
            });
        });

        // Add click handlers for Add to Ontology buttons
        document.querySelectorAll('.add-to-ontology-btn').forEach(function(button) {
            button.addEventListener('click', function(e) {
                e.preventDefault();
                e.stopPropagation();
                const chunkId = this.getAttribute('data-chunk-id');
                startAddToOntology(chunkId, this);
            });
        });
    }

    function ontologyStatusKey(chunkId) {
        return `add-ontology-${chunkId}`;
    }

    function findAddOntologyStatusDiv(chunkId) {
        return document.getElementById(`add-ontology-status-${chunkId}`)
            || document.getElementById(`dynamic-add-ontology-status-${chunkId}`)
            || document.querySelector(`.add-ontology-status[data-chunk-id="${chunkId}"]`);
    }

    function ensureAddOntologyStatusDiv(chunkId, button) {
        let statusDiv = findAddOntologyStatusDiv(chunkId);
        if (statusDiv) {
            return statusDiv;
        }
        const host = button.closest('.alert') || button.closest('.rdf-results') || button.parentElement;
        if (!host) return null;
        statusDiv = document.createElement('div');
        statusDiv.id = `add-ontology-status-${chunkId}`;
        statusDiv.className = 'add-ontology-status mt-2';
        statusDiv.setAttribute('data-chunk-id', chunkId);
        statusDiv.innerHTML = `
            <div class="alert alert-info mb-0">
                <div class="d-flex align-items-center mb-2">
                    <div class="spinner-border spinner-border-sm me-2" role="status">
                        <span class="visually-hidden">Adding...</span>
                    </div>
                    <div class="flex-grow-1">
                        <div class="fw-bold status-step">Starting...</div>
                        <div class="small text-muted status-duration">Duration: <span class="duration">0s</span></div>
                    </div>
                </div>
                <div class="status-log">
                    <div class="fw-bold small mb-1">Add to ontology log</div>
                    <ul class="list-unstyled small mb-0 status-log-list"></ul>
                </div>
            </div>
        `;
        host.appendChild(statusDiv);
        return statusDiv;
    }

    function startAddToOntology(chunkId, button) {
        const statusKey = ontologyStatusKey(chunkId);
        const statusDiv = ensureAddOntologyStatusDiv(chunkId, button);
        if (!statusDiv) {
            alert('Could not show add-to-ontology status panel');
            return;
        }

        statusDiv.style.display = 'block';
        const alertDiv = statusDiv.querySelector('.alert');
        if (alertDiv) {
            alertDiv.classList.remove('alert-success', 'alert-danger');
            alertDiv.classList.add('alert-info');
        }
        const spinner = statusDiv.querySelector('.spinner-border');
        if (spinner) spinner.style.display = '';
        const statusStep = statusDiv.querySelector('.status-step');
        if (statusStep) statusStep.textContent = 'Starting add to ontology...';
        const duration = statusDiv.querySelector('.duration');
        if (duration) duration.textContent = '0s';

        // Reuse the process-log helpers with the ontology status key as the "chunkId"
        resetLog(statusKey);
        // Point helpers at this status div by temporarily aliasing its id
        const originalId = statusDiv.id;
        statusDiv.id = `status-${statusKey}`;
        renderStepLog(statusKey, ['Starting add to ontology...']);

        button.disabled = true;
        const original = button.innerHTML;
        button.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Adding...';

        inFlightPolls.set(statusKey, true);
        pollOntologyStatus(statusKey, statusDiv, originalId);

        fetch(`/api/knowledge-chunks/${chunkId}/add-to-ontology`, { method: 'POST' })
            .then(response => response.json().then(body => ({ ok: response.ok, body })))
            .then(({ ok, body }) => {
                // Final poll sync; status service already has completed/failed steps
                return fetch(`/knowledge-chunk-status/${statusKey}`)
                    .then(r => r.json())
                    .then(data => {
                        finishAddOntologyUi(statusKey, statusDiv, originalId, data, ok, body);
                    })
                    .catch(() => {
                        finishAddOntologyUi(statusKey, statusDiv, originalId, {
                            status: ok ? 'completed' : 'error',
                            currentStep: ok ? (body.message || 'Added to ontology') : (body.error || 'Failed'),
                            steps: ok
                                ? ['Starting add to ontology...', body.message || 'Added to ontology']
                                : ['Starting add to ontology...', body.error || 'Failed']
                        }, ok, body);
                    });
            })
            .catch(err => {
                console.error('Add to ontology failed', err);
                finishAddOntologyUi(statusKey, statusDiv, originalId, {
                    status: 'error',
                    currentStep: 'Add to ontology failed',
                    steps: ['Starting add to ontology...', `Error: ${err.message || err}`]
                }, false, { error: err.message || String(err) });
            })
            .finally(() => {
                button.disabled = false;
                button.innerHTML = original;
            });
    }

    function pollOntologyStatus(statusKey, statusDiv, originalId) {
        if (inFlightPolls.get(statusKey) === false) {
            return;
        }
        fetch(`/knowledge-chunk-status/${statusKey}`)
            .then(response => response.json())
            .then(data => {
                if (!data || data.error) {
                    scheduleOntologyPoll(statusKey, statusDiv, originalId);
                    return;
                }
                const previousId = statusDiv.id;
                statusDiv.id = `status-${statusKey}`;
                const statusStep = statusDiv.querySelector('.status-step');
                const duration = statusDiv.querySelector('.duration');
                if (statusStep) statusStep.textContent = data.currentStep || 'Working...';
                if (duration) duration.textContent = data.duration || data.formattedDuration || '0s';
                syncStepLogFromStatus(statusKey, data);
                statusDiv.id = previousId;

                const statusValue = (data.status || '').toString().toLowerCase();
                if (statusValue === 'completed' || statusValue === 'error') {
                    inFlightPolls.set(statusKey, false);
                    return;
                }
                scheduleOntologyPoll(statusKey, statusDiv, originalId);
            })
            .catch(() => scheduleOntologyPoll(statusKey, statusDiv, originalId));
    }

    function scheduleOntologyPoll(statusKey, statusDiv, originalId) {
        if (inFlightPolls.get(statusKey) === false) return;
        if (pollTimers.has(statusKey)) {
            clearTimeout(pollTimers.get(statusKey));
        }
        const t = setTimeout(() => pollOntologyStatus(statusKey, statusDiv, originalId), 500);
        pollTimers.set(statusKey, t);
    }

    function finishAddOntologyUi(statusKey, statusDiv, originalId, data, ok, body) {
        inFlightPolls.set(statusKey, false);
        if (pollTimers.has(statusKey)) {
            clearTimeout(pollTimers.get(statusKey));
            pollTimers.delete(statusKey);
        }

        statusDiv.id = `status-${statusKey}`;
        syncStepLogFromStatus(statusKey, data || {});
        statusDiv.id = originalId;

        const spinner = statusDiv.querySelector('.spinner-border');
        if (spinner) spinner.style.display = 'none';
        const alertDiv = statusDiv.querySelector('.alert');
        if (alertDiv) {
            alertDiv.classList.remove('alert-info');
            alertDiv.classList.add(ok ? 'alert-success' : 'alert-danger');
        }
        const statusStep = statusDiv.querySelector('.status-step');
        if (statusStep) {
            statusStep.textContent = ok
                ? (body && body.message ? body.message : 'Added to ontology successfully')
                : (body && body.error ? body.error : 'Add to ontology failed');
        }
        // Re-render checks without spinner on latest step
        statusDiv.id = `status-${statusKey}`;
        const steps = stepLogsByChunk.get(statusKey) || [];
        renderStepLog(statusKey, steps);
        statusDiv.id = originalId;
    }
    
    function viewRdfContent(chunkId, chunkTitle) {
        console.log('Fetching RDF content for chunk:', chunkId);
        
        const button = document.querySelector(`.view-rdf-btn[data-chunk-id="${chunkId}"]`);
        if (button) {
            button.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Loading...';
            button.disabled = true;
        }
        
        fetchRdfContent(chunkId)
            .then(content => {
                if (content) {
                    showRdfModal(chunkTitle, content);
                } else {
                    console.log('RDF not ready yet; waiting for completion...');
                    return waitForRdfContent(chunkId).then(readyContent => {
                        showRdfModal(chunkTitle, readyContent);
                    });
                }
            })
            .catch(err => {
                console.error('Error fetching RDF content:', err);
                alert('RDF not available yet. Please try again in a few seconds.');
            })
            .finally(() => {
                if (button) {
                    button.innerHTML = '<i class="fas fa-eye me-1"></i>View RDF';
                    button.disabled = false;
                }
            });
    }
    
    function visualizeRdfContent(chunkId, chunkTitle) {
        console.log('Visualizing RDF content for chunk:', chunkId);
        const button = document.querySelector(`.visualize-rdf-btn[data-chunk-id="${chunkId}"]`);
        if (button) {
            button.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Loading...';
            button.disabled = true;
        }
        // Prefer processed graph endpoint which returns graph JSON shape
        fetch(`/api/knowledge-chunks/${chunkId}/graph`)
            .then(r => {
                if (r.status === 204) throw new Error('No graph yet');
                return r.json();
            })
            .then(graph => {
                renderForceGraph(chunkTitle, graph);
            })
            .catch(() => {
                // Fallback to RDF -> local transform
                fetchRdfContent(chunkId)
                    .then(content => {
                        if (!content) return waitForRdfContent(chunkId);
                        return content;
                    })
                    .then(content => {
                        // Simple client-side fallback visualization
                        createRdfVisualization(chunkTitle, content);
                    })
                    .catch(err => {
                        console.error('Visualization failed:', err);
                        alert('Graph not ready yet. Please try again shortly.');
                    });
            })
            .finally(() => {
                if (button) {
                    button.innerHTML = '<i class="fas fa-project-diagram me-1"></i>Visualize';
                    button.disabled = false;
                }
            });
    }

    function renderForceGraph(title, graph) {
        // Reuse the same modal/container as SPARQL visualization
        const modalEl = document.getElementById('graphModal');
        const svg = document.getElementById('graphSvg');
        if (!modalEl || !svg) {
            alert('Graph container not found');
            return;
        }
        // Clear svg
        while (svg.firstChild) svg.removeChild(svg.firstChild);
        const nodes = graph.nodes || [];
        const links = graph.links || [];
        const width = svg.clientWidth || 900;
        const height = svg.clientHeight || 600;

        const sim = d3.forceSimulation(nodes)
            .force('link', d3.forceLink(links).id(d => d.index).distance(80))
            .force('charge', d3.forceManyBody().strength(-250))
            .force('center', d3.forceCenter(width / 2, height / 2));

        const link = d3.select(svg)
            .append('g')
            .attr('stroke', '#999')
            .attr('stroke-opacity', 0.6)
            .selectAll('line')
            .data(links)
            .enter().append('line')
            .attr('stroke-width', 1.5);

        const node = d3.select(svg)
            .append('g')
            .attr('stroke', '#fff')
            .attr('stroke-width', 1.5)
            .selectAll('circle')
            .data(nodes)
            .enter().append('circle')
            .attr('r', 6)
            .attr('fill', '#1f77b4')
            .call(drag(sim));

        const labels = d3.select(svg)
            .append('g')
            .selectAll('text')
            .data(nodes)
            .enter().append('text')
            .attr('font-size', '10px')
            .attr('dx', 8)
            .attr('dy', '0.31em')
            .text(d => d.label || d.id);

        sim.on('tick', () => {
            link.attr('x1', d => d.source.x)
                .attr('y1', d => d.source.y)
                .attr('x2', d => d.target.x)
                .attr('y2', d => d.target.y);
            node.attr('cx', d => d.x)
                .attr('cy', d => d.y);
            labels.attr('x', d => d.x)
                .attr('y', d => d.y);
        });

        new bootstrap.Modal(modalEl).show();
    }

    function drag(sim) {
        function dragstarted(event, d) {
            if (!event.active) sim.alphaTarget(0.3).restart();
            d.fx = d.x;
            d.fy = d.y;
        }
        function dragged(event, d) {
            d.fx = event.x;
            d.fy = event.y;
        }
        function dragended(event, d) {
            if (!event.active) sim.alphaTarget(0);
            d.fx = null;
            d.fy = null;
        }
        return d3.drag().on('start', dragstarted).on('drag', dragged).on('end', dragended);
    }

    // Helpers for RDF readiness
    function fetchRdfContent(chunkId) {
        return fetch(`/knowledge-chunk-rdf/${chunkId}`)
            .then(r => r.json())
            .then(d => (d && d.rdfContent ? d.rdfContent : null))
            .catch(() => null);
    }

    function waitForRdfContent(chunkId, maxAttempts = 30, delayMs = 1000) {
        return new Promise((resolve, reject) => {
            let attempts = 0;
            const tick = () => {
                attempts += 1;
                // First check processing status
                fetch(`/knowledge-chunk-status/${chunkId}`)
                    .then(r => r.json())
                    .then(status => {
                        const statusValue = (status.status || '').toString().toLowerCase();
                        const isCompleted = status.processed === true || statusValue === 'completed';
                        if (!isCompleted) {
                            if (attempts >= maxAttempts) return reject(new Error('Timed out waiting for completion'));
                            return setTimeout(tick, delayMs);
                        }
                        // Now fetch RDF
                        return fetchRdfContent(chunkId).then(content => {
                            if (content) return resolve(content);
                            if (attempts >= maxAttempts) return reject(new Error('Timed out waiting for RDF content'));
                            setTimeout(tick, delayMs);
                        });
                    })
                    .catch(() => {
                        if (attempts >= maxAttempts) return reject(new Error('Timed out waiting for status'));
                        setTimeout(tick, delayMs);
                    });
            };
            tick();
        });
    }
    
    function showRdfModal(title, content) {
        console.log('Showing RDF modal for:', title);
        
        // Update modal content
        const modalTitle = document.getElementById('rdfChunkTitle');
        const modalContent = document.getElementById('rdfContent');
        
        if (modalTitle) modalTitle.textContent = title;
        if (modalContent) modalContent.textContent = content;
        
        // Show modal
        const modal = new bootstrap.Modal(document.getElementById('rdfModal'));
        modal.show();
    }
    
    function createRdfVisualization(title, rdfContent) {
        console.log('Creating RDF visualization for:', title);
        
        // For now, show a simple alert with the RDF content
        // In a real implementation, this would create a graph visualization
        alert('RDF Visualization for: ' + title + '\n\nRDF Content:\n' + rdfContent.substring(0, 500) + '...');
        
        // TODO: Implement actual graph visualization using D3.js or similar
        // This would parse the RDF content and create an interactive graph
    }
    
    // Initialize RDF buttons when DOM is loaded
    initializeRdfButtons();
    
    // Initialize modal buttons
    initializeModalButtons();

    // Create New Database: progress + refresh list
    initializeCreateRepositoryForm();

    function createRepoStatusId(name) {
        const safe = String(name || 'unknown').trim().replace(/[^a-zA-Z0-9_-]/g, '_');
        return `create-repo-${safe}`;
    }

    function initializeCreateRepositoryForm() {
        const form = document.getElementById('create-repository-form');
        if (!form) return;

        form.addEventListener('submit', function (e) {
            e.preventDefault();
            const nameInput = document.getElementById('create-repository-name');
            const button = document.getElementById('create-repository-btn');
            const statusDiv = document.getElementById('create-repo-status');
            if (!nameInput || !button || !statusDiv) return;

            const name = (nameInput.value || '').trim();
            if (!name || !/^[a-zA-Z0-9_-]+$/.test(name)) {
                alert('Database names can contain letters, numbers, underscores, and hyphens only.');
                return;
            }

            const statusKey = createRepoStatusId(name);
            const originalId = statusDiv.id || 'create-repo-status';
            const originalButtonHtml = button.innerHTML;

            statusDiv.style.display = 'block';
            const alertDiv = statusDiv.querySelector('.alert');
            if (alertDiv) {
                alertDiv.classList.remove('alert-success', 'alert-danger');
                alertDiv.classList.add('alert-info');
            }
            const spinner = statusDiv.querySelector('.spinner-border');
            if (spinner) spinner.style.display = '';
            const statusStep = statusDiv.querySelector('.status-step');
            if (statusStep) statusStep.textContent = 'Starting database creation...';
            const duration = statusDiv.querySelector('.duration');
            if (duration) duration.textContent = '0s';

            resetLog(statusKey);
            statusDiv.id = `status-${statusKey}`;
            renderStepLog(statusKey, ['Starting database creation...']);
            statusDiv.id = originalId;

            button.disabled = true;
            button.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Creating...';
            nameInput.disabled = true;

            inFlightPolls.set(statusKey, true);
            pollCreateRepoStatus(statusKey, statusDiv, originalId);

            fetch(`/api/sparql/repositories?name=${encodeURIComponent(name)}`, { method: 'POST' })
                .then(response => response.json().then(body => ({ ok: response.ok, status: response.status, body })))
                .then(({ ok, body }) => {
                    const id = (body && body.statusId) || statusKey;
                    if (!ok) {
                        finishCreateRepoUi(id, statusDiv, originalId, {
                            status: 'error',
                            currentStep: (body && body.error) || 'Failed to start creation',
                            steps: ['Starting database creation...', (body && body.error) || 'Failed to start creation']
                        }, false, body);
                        return;
                    }
                    // Keep polling until status service reports completed/error
                    return waitForCreateRepoCompletion(id, statusDiv, originalId)
                        .then(data => {
                            const success = (data.status || '').toString().toLowerCase() === 'completed';
                            finishCreateRepoUi(id, statusDiv, originalId, data, success, {
                                message: success
                                    ? `Repository '${name}' created successfully`
                                    : (data.error || data.currentStep || 'Creation failed'),
                                error: success ? null : (data.error || data.currentStep || 'Creation failed'),
                                repository: name
                            });
                            if (success) {
                                nameInput.value = '';
                                refreshRepositoryList(name);
                            }
                        });
                })
                .catch(err => {
                    console.error('Create repository failed', err);
                    finishCreateRepoUi(statusKey, statusDiv, originalId, {
                        status: 'error',
                        currentStep: 'Create database failed',
                        steps: ['Starting database creation...', `Error: ${err.message || err}`]
                    }, false, { error: err.message || String(err) });
                })
                .finally(() => {
                    button.disabled = false;
                    button.innerHTML = originalButtonHtml;
                    nameInput.disabled = false;
                });
        });
    }

    function pollCreateRepoStatus(statusKey, statusDiv, originalId) {
        if (inFlightPolls.get(statusKey) === false) {
            return;
        }
        fetch(`/knowledge-chunk-status/${statusKey}`)
            .then(response => response.json())
            .then(data => {
                if (!data || data.error) {
                    scheduleCreateRepoPoll(statusKey, statusDiv, originalId);
                    return;
                }
                const previousId = statusDiv.id;
                statusDiv.id = `status-${statusKey}`;
                const statusStep = statusDiv.querySelector('.status-step');
                const duration = statusDiv.querySelector('.duration');
                if (statusStep) statusStep.textContent = data.currentStep || 'Working...';
                if (duration) duration.textContent = data.duration || data.formattedDuration || '0s';
                syncStepLogFromStatus(statusKey, data);
                statusDiv.id = previousId;

                const statusValue = (data.status || '').toString().toLowerCase();
                if (statusValue === 'completed' || statusValue === 'error') {
                    inFlightPolls.set(statusKey, false);
                    return;
                }
                scheduleCreateRepoPoll(statusKey, statusDiv, originalId);
            })
            .catch(() => scheduleCreateRepoPoll(statusKey, statusDiv, originalId));
    }

    function scheduleCreateRepoPoll(statusKey, statusDiv, originalId) {
        if (inFlightPolls.get(statusKey) === false) return;
        if (pollTimers.has(statusKey)) {
            clearTimeout(pollTimers.get(statusKey));
        }
        const t = setTimeout(() => pollCreateRepoStatus(statusKey, statusDiv, originalId), 500);
        pollTimers.set(statusKey, t);
    }

    function waitForCreateRepoCompletion(statusKey, statusDiv, originalId) {
        return new Promise((resolve) => {
            const check = () => {
                fetch(`/knowledge-chunk-status/${statusKey}`)
                    .then(r => r.json())
                    .then(data => {
                        if (!data || data.error) {
                            setTimeout(check, 500);
                            return;
                        }
                        const previousId = statusDiv.id;
                        statusDiv.id = `status-${statusKey}`;
                        const statusStep = statusDiv.querySelector('.status-step');
                        const duration = statusDiv.querySelector('.duration');
                        if (statusStep) statusStep.textContent = data.currentStep || 'Working...';
                        if (duration) duration.textContent = data.duration || data.formattedDuration || '0s';
                        syncStepLogFromStatus(statusKey, data);
                        statusDiv.id = previousId;

                        const statusValue = (data.status || '').toString().toLowerCase();
                        if (statusValue === 'completed' || statusValue === 'error') {
                            inFlightPolls.set(statusKey, false);
                            resolve(data);
                            return;
                        }
                        if (inFlightPolls.get(statusKey) !== false) {
                            // parallel pollCreateRepoStatus may already be running
                        }
                        setTimeout(check, 500);
                    })
                    .catch(() => setTimeout(check, 500));
            };
            check();
        });
    }

    function finishCreateRepoUi(statusKey, statusDiv, originalId, data, ok, body) {
        inFlightPolls.set(statusKey, false);
        if (pollTimers.has(statusKey)) {
            clearTimeout(pollTimers.get(statusKey));
            pollTimers.delete(statusKey);
        }

        statusDiv.id = `status-${statusKey}`;
        syncStepLogFromStatus(statusKey, data || {});
        statusDiv.id = originalId;

        const spinner = statusDiv.querySelector('.spinner-border');
        if (spinner) spinner.style.display = 'none';
        const alertDiv = statusDiv.querySelector('.alert');
        if (alertDiv) {
            alertDiv.classList.remove('alert-info');
            alertDiv.classList.add(ok ? 'alert-success' : 'alert-danger');
        }
        const statusStep = statusDiv.querySelector('.status-step');
        if (statusStep) {
            statusStep.textContent = ok
                ? (body && body.message ? body.message : 'Database created successfully')
                : (body && body.error ? body.error : 'Database creation failed');
        }
        statusDiv.id = `status-${statusKey}`;
        const steps = stepLogsByChunk.get(statusKey) || [];
        renderStepLog(statusKey, steps);
        statusDiv.id = originalId;
    }

    function refreshRepositoryList(createdName) {
        const list = document.getElementById('repository-list');
        const empty = document.getElementById('repository-list-empty');
        if (!list) return;

        const current = list.getAttribute('data-current-repository') || '';

        fetch('/api/sparql/repositories')
            .then(r => {
                if (!r.ok) throw new Error('Failed to load repositories');
                return r.json();
            })
            .then(repos => {
                if (!Array.isArray(repos)) return;
                list.innerHTML = '';
                if (empty) {
                    empty.style.display = repos.length === 0 ? '' : 'none';
                }
                repos.forEach(repo => {
                    const form = document.createElement('form');
                    form.action = '/switch-repository';
                    form.method = 'post';
                    form.className = 'd-inline repository-item';
                    const input = document.createElement('input');
                    input.type = 'hidden';
                    input.name = 'repositoryName';
                    input.value = repo;
                    const button = document.createElement('button');
                    button.type = 'submit';
                    button.className = 'badge border-0 ' + (repo === current ? 'bg-primary' : 'bg-secondary');
                    button.style.cursor = 'pointer';
                    if (createdName && repo === createdName) {
                        button.classList.add('border', 'border-warning');
                    }
                    const span = document.createElement('span');
                    span.textContent = repo;
                    button.appendChild(span);
                    form.appendChild(input);
                    form.appendChild(button);
                    list.appendChild(form);
                });

                document.querySelectorAll('.repository-select').forEach(select => {
                    const selected = select.value;
                    const placeholder = select.querySelector('option[value=""]');
                    select.innerHTML = '';
                    if (placeholder) {
                        select.appendChild(placeholder);
                    } else {
                        const opt = document.createElement('option');
                        opt.value = '';
                        opt.textContent = 'Select a repository...';
                        select.appendChild(opt);
                    }
                    repos.forEach(repo => {
                        const opt = document.createElement('option');
                        opt.value = repo;
                        opt.textContent = repo;
                        if (repo === selected) opt.selected = true;
                        select.appendChild(opt);
                    });
                });
            })
            .catch(err => console.error('Failed to refresh repository list:', err));
    }
    
    function initializeModalButtons() {
        console.log('Initializing modal buttons...');
        
        // Copy RDF button in modal
        const copyRdfBtn = document.getElementById('copyRdfBtn');
        if (copyRdfBtn) {
            copyRdfBtn.addEventListener('click', function() {
                const rdfContent = document.getElementById('rdfContent');
                if (rdfContent) {
                    navigator.clipboard.writeText(rdfContent.textContent).then(function() {
                        // Show success feedback
                        const originalText = this.innerHTML;
                        this.innerHTML = '<i class="fas fa-check me-1"></i>Copied!';
                        this.classList.remove('btn-outline-primary');
                        this.classList.add('btn-success');
                        
                        setTimeout(() => {
                            this.innerHTML = originalText;
                            this.classList.remove('btn-success');
                            this.classList.add('btn-outline-primary');
                        }, 2000);
                    }.bind(this)).catch(function(err) {
                        console.error('Failed to copy RDF content: ', err);
                        alert('Failed to copy RDF content to clipboard');
                    });
                }
            });
        }
        
        // Visualize RDF button in modal
        const visualizeRdfBtn = document.getElementById('visualizeRdfBtn');
        if (visualizeRdfBtn) {
            visualizeRdfBtn.addEventListener('click', function() {
                const rdfContent = document.getElementById('rdfContent');
                const chunkTitle = document.getElementById('rdfChunkTitle');
                
                if (rdfContent && chunkTitle) {
                    createRdfVisualization(chunkTitle.textContent, rdfContent.textContent);
                }
            });
        }
    }
});
