/* Offline lesson interactions: no network, no external libraries. */
(function () {
    'use strict';

    /* ---------------------- reading progress + print ---------------------- */
    var progressBar = document.getElementById('readingProgress');

    function updateProgress() {
        var doc = document.documentElement;
        var scrollTop = window.pageYOffset || doc.scrollTop || 0;
        var scrollable = doc.scrollHeight - window.innerHeight;
        var ratio = scrollable > 0 ? Math.min(1, Math.max(0, scrollTop / scrollable)) : 0;
        if (progressBar) {
            progressBar.style.width = (ratio * 100).toFixed(2) + '%';
        }
    }

    window.addEventListener('scroll', updateProgress, { passive: true });
    window.addEventListener('resize', updateProgress);
    updateProgress();

    var printButton = document.querySelector('[data-print]');
    if (printButton) {
        printButton.addEventListener('click', function () {
            window.print();
        });
    }

    /* ------------------------------- copy code ----------------------------- */
    function fallbackCopy(text) {
        var textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.setAttribute('readonly', '');
        textarea.style.position = 'fixed';
        textarea.style.left = '-9999px';
        document.body.appendChild(textarea);
        textarea.select();
        var copied = false;
        try {
            copied = document.execCommand('copy');
        } catch (error) {
            copied = false;
        }
        document.body.removeChild(textarea);
        return copied;
    }

    function copyText(text, done) {
        if (navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(function () {
                done(true);
            }, function () {
                done(fallbackCopy(text));
            });
        } else {
            done(fallbackCopy(text));
        }
    }

    document.querySelectorAll('[data-code-block]').forEach(function (block) {
        var button = block.querySelector('[data-copy-code]');
        if (!button) {
            return;
        }
        var original = button.textContent;
        var resetTimer = null;
        button.addEventListener('click', function () {
            var panel = block.querySelector('.code-panel.is-active') || block.querySelector('.code-panel');
            var code = panel ? panel.querySelector('code') : null;
            var text = code ? code.textContent : '';
            copyText(text, function (ok) {
                button.textContent = ok ? '已复制' : '复制失败';
                button.classList.toggle('is-done', ok);
                if (resetTimer !== null) {
                    window.clearTimeout(resetTimer);
                }
                resetTimer = window.setTimeout(function () {
                    button.textContent = original;
                    button.classList.remove('is-done');
                    resetTimer = null;
                }, 1600);
            });
        });
    });

    /* --------------------------- code variant tabs ------------------------- */
    document.querySelectorAll('[data-code-block]').forEach(function (block) {
        var tabs = block.querySelectorAll('[data-code-tab]');
        var panels = block.querySelectorAll('[data-code-panel]');
        tabs.forEach(function (tab) {
            tab.addEventListener('click', function () {
                var key = tab.getAttribute('data-code-tab');
                tabs.forEach(function (candidate) {
                    var active = candidate === tab;
                    candidate.classList.toggle('is-active', active);
                    candidate.setAttribute('aria-selected', active ? 'true' : 'false');
                });
                panels.forEach(function (panel) {
                    var active = panel.getAttribute('data-code-panel') === key;
                    panel.classList.toggle('is-active', active);
                    if (active) {
                        panel.removeAttribute('hidden');
                    } else {
                        panel.setAttribute('hidden', '');
                    }
                });
            });
        });
    });

    /* ------------------------------ quiz check ----------------------------- */
    document.querySelectorAll('.quiz').forEach(function (quiz) {
        var correct = quiz.getAttribute('data-correct') || '';
        var feedback = quiz.querySelector('.quiz__feedback');
        var explanation = quiz.querySelector('.quiz__explanation');
        var options = quiz.querySelectorAll('.quiz-option');

        options.forEach(function (option) {
            option.addEventListener('click', function () {
                var chosen = option.getAttribute('data-key') || '';
                var ok = chosen === correct;

                quiz.classList.toggle('is-correct', ok);
                quiz.classList.toggle('is-wrong', !ok);
                option.classList.toggle('is-correct', ok);
                option.classList.toggle('is-wrong', !ok);

                var mark = option.querySelector('.quiz-option__mark');
                if (mark) {
                    mark.textContent = ok ? '✓' : '✗';
                }
                if (feedback) {
                    feedback.textContent = ok ? '✓ 回答正确！' : '✗ 再想一想，看看下面的解析。';
                }
                if (explanation) {
                    explanation.hidden = false;
                }
                if (ok) {
                    options.forEach(function (other) {
                        if (other !== option) {
                            other.disabled = true;
                        }
                    });
                }
            });
        });
    });

    /* ------------------------------- terms --------------------------------- */
    var terms = document.querySelectorAll('.term');

    function closeTerms(except) {
        terms.forEach(function (term) {
            if (term !== except) {
                term.classList.remove('is-open');
                term.setAttribute('aria-expanded', 'false');
            }
        });
    }

    terms.forEach(function (term) {
        term.addEventListener('click', function (event) {
            event.stopPropagation();
            var nextOpen = !term.classList.contains('is-open');
            closeTerms(term);
            term.classList.toggle('is-open', nextOpen);
            term.setAttribute('aria-expanded', nextOpen ? 'true' : 'false');
        });
    });

    document.addEventListener('click', function () {
        closeTerms(null);
    });
    document.addEventListener('keydown', function (event) {
        if (event.key === 'Escape') {
            closeTerms(null);
        }
    });

    /* ----------------------------- TOC scrollspy --------------------------- */
    var tocLinks = Array.prototype.slice.call(document.querySelectorAll('.toc a[href^="#"]'));
    if (tocLinks.length && 'IntersectionObserver' in window) {
        var linkById = {};
        tocLinks.forEach(function (link) {
            var id = link.getAttribute('href').slice(1);
            var target = document.getElementById(id);
            if (target) {
                linkById[id] = link;
            }
        });
        var observer = new IntersectionObserver(function (entries) {
            entries.forEach(function (entry) {
                if (!entry.isIntersecting) {
                    return;
                }
                tocLinks.forEach(function (link) {
                    link.classList.remove('is-current');
                    link.removeAttribute('aria-current');
                });
                var current = linkById[entry.target.id];
                if (current) {
                    current.classList.add('is-current');
                    current.setAttribute('aria-current', 'true');
                }
            });
        }, { rootMargin: '-15% 0px -70% 0px', threshold: 0 });

        Object.keys(linkById).forEach(function (id) {
            observer.observe(document.getElementById(id));
        });
    }
})();
