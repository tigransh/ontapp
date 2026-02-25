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
                const statusOutput = statusDiv.querySelector('.status-output');
                const duration = statusDiv.querySelector('.duration');

                if (statusStep) statusStep.textContent = 'Starting processing...';
                if (statusOutput) statusOutput.textContent = 'Initializing Python environment...';
                if (duration) duration.textContent = '0s';

                ensureLogContainer(statusDiv, chunkId);
                resetLog(chunkId);
                appendStep(chunkId, 'Initializing Python environment...');
            } else {
                console.log('Status div not found for chunk:', chunkId, '- creating dynamically');
                // Create status div dynamically if it doesn't exist
                statusDiv = createStatusDiv(chunkId);
                if (statusDiv) {
                    console.log('Dynamic status div created for chunk:', chunkId);
                    ensureLogContainer(statusDiv, chunkId);
                    resetLog(chunkId);
                    appendStep(chunkId, 'Initializing Python environment...');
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
                        const statusOutput = statusDiv.querySelector('.status-output');
                        const duration = statusDiv.querySelector('.duration');

                        if (statusStep) statusStep.textContent = data.currentStep || 'Processing...';
                        if (statusOutput) statusOutput.textContent = data.pythonOutput || 'Working...';
                        if (duration) duration.textContent = data.duration || '0s';

                        // Append step to log if it changed
                        if (data.currentStep) {
                            if (lastStepByChunk.get(chunkId) !== data.currentStep) {
                                appendStep(chunkId, data.currentStep);
                                lastStepByChunk.set(chunkId, data.currentStep);
                            }
                        }

                        // Parse and append any new STATUS lines from pythonOutput
                        if (data.pythonOutput) {
                            extractAndAppendStatusLines(chunkId, data.pythonOutput);
                        }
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
                        const statusOutput = statusDiv.querySelector('.status-output');
                        const duration = statusDiv.querySelector('.duration');

                        if (statusStep) {
                            statusStep.textContent = 'Processing completed successfully!';
                            console.log('Status step updated to:', statusStep.textContent);
                        }
                        if (statusOutput) {
                            statusOutput.textContent = data.pythonOutput || 'Processing finished';
                            console.log('Status output updated to:', statusOutput.textContent);
                        }
                        if (duration) {
                            duration.textContent = data.duration || '0s';
                            console.log('Duration updated to:', duration.textContent);
                        }

                        // Ensure log container exists and append final step
                        ensureLogContainer(statusDiv, chunkId);
                        appendStep(chunkId, 'Processing completed successfully');

                        // Also parse any remaining STATUS lines from pythonOutput
                        if (data.pythonOutput) {
                            extractAndAppendStatusLines(chunkId, data.pythonOutput);
                        }
                        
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
                        const statusOutput = statusDiv.querySelector('.status-output');

                        if (statusStep) statusStep.textContent = 'Processing Failed';
                        if (statusOutput) statusOutput.textContent = data.pythonOutput || 'An error occurred';
                        ensureLogContainer(statusDiv, chunkId);
                        appendStep(chunkId, `Error: ${data.pythonOutput || 'An error occurred'}`);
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
                <div class="d-flex align-items-center">
                    <div class="spinner-border spinner-border-sm me-2" role="status">
                        <span class="visually-hidden">Processing...</span>
                    </div>
                    <div class="flex-grow-1">
                        <div class="fw-bold status-step">Starting processing...</div>
                        <div class="small text-muted status-output">Initializing Python environment...</div>
                        <div class="small text-muted status-duration">Duration: <span class="duration">0s</span></div>
                    </div>
                </div>
            </div>
            <div class="status-log card card-body py-2">
                <div class="fw-bold mb-1">Steps</div>
                <ul class="list-unstyled small mb-0"></ul>
            </div>
        `;
        
        // Insert the status div after the card footer
        cardFooter.parentNode.insertBefore(statusDiv, cardFooter.nextSibling);
        
        console.log('Status div created and inserted for chunk:', chunkId);
        return statusDiv;
    }

    function ensureLogContainer(statusDiv, chunkId) {
        let log = statusDiv.querySelector('.status-log ul');
        if (!log) {
            const wrapper = document.createElement('div');
            wrapper.className = 'status-log card card-body py-2';
            wrapper.innerHTML = '<div class="fw-bold mb-1">Steps</div><ul class="list-unstyled small mb-0"></ul>';
            statusDiv.appendChild(wrapper);
            log = wrapper.querySelector('ul');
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
            const log = statusDiv.querySelector('.status-log ul');
            if (log) {
                log.innerHTML = '';
            }
        }
    }

    function appendStep(chunkId, step) {
        const statusDiv = document.getElementById(`status-${chunkId}`);
        if (!statusDiv) return;
        const log = ensureLogContainer(statusDiv, chunkId);
        const steps = stepLogsByChunk.get(chunkId) || [];
        steps.push(step);
        stepLogsByChunk.set(chunkId, steps);

        const li = document.createElement('li');
        const ts = new Date().toLocaleTimeString();
        li.textContent = `[${ts}] ${step}`;
        log.appendChild(li);
        // Auto-scroll to bottom if overflowed
        const parent = log.parentElement;
        if (parent && parent.scrollHeight > parent.clientHeight) {
            parent.scrollTop = parent.scrollHeight;
        }
    }

    function extractAndAppendStatusLines(chunkId, pythonOutput) {
        try {
            const seen = stepSeenByChunk.get(chunkId) || new Set();
            const lines = pythonOutput.split(/\r?\n/);
            for (const line of lines) {
                const idx = line.indexOf('STATUS: ');
                if (idx >= 0) {
                    const msg = line.substring(idx + 8).trim();
                    if (msg && !seen.has(msg)) {
                        appendStep(chunkId, msg);
                        seen.add(msg);
                    }
                }
            }
            stepSeenByChunk.set(chunkId, seen);
        } catch (e) {
            console.warn('Failed to parse STATUS lines:', e);
        }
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
                this.disabled = true;
                const original = this.innerHTML;
                this.innerHTML = '<i class="fas fa-spinner fa-spin me-1"></i>Adding...';
                fetch(`/api/knowledge-chunks/${chunkId}/add-to-ontology`, { method: 'POST' })
                    .then(response => {
                        if (!response.ok) {
                            // If response is not OK, try to parse error message
                            return response.json().then(err => {
                                throw new Error(err.error || `HTTP ${response.status}: ${response.statusText}`);
                            });
                        }
                        return response.json();
                    })
                    .then(resp => {
                        if (resp.error) {
                            alert('Error: ' + resp.error);
                        } else {
                            alert(resp.message || 'Added to ontology');
                        }
                    })
                    .catch(err => {
                        console.error('Add to ontology failed', err);
                        alert('Failed to add to ontology: ' + (err.message || err));
                    })
                    .finally(() => {
                        this.disabled = false;
                        this.innerHTML = original;
                    });
            });
        });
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
