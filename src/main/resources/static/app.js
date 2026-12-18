document.querySelectorAll('[data-toggle-form]').forEach(button => {
  button.addEventListener('click', () => {
    const form = document.getElementById(button.dataset.toggleForm);
    form.hidden = !form.hidden;
    button.setAttribute('aria-expanded', String(!form.hidden));
    if (!form.hidden) form.querySelector('input').focus();
  });
});
const alert = document.querySelector('[role="alert"]');
if (alert) alert.focus();
const review = document.querySelector('#review');
let pendingForm;
let submitter;
document.querySelectorAll('[data-money-form]').forEach(form => {
  form.addEventListener('submit', event => {
    event.preventDefault();
    pendingForm = form;
    submitter = event.submitter;
    const amount = new Intl.NumberFormat('en-US', {style:'currency',currency:'USD'}).format(form.elements.amount.value);
    document.getElementById('review-action').textContent = form.dataset.moneyForm;
    document.getElementById('review-from').textContent = form.dataset.from;
    document.getElementById('review-to').textContent = form.elements.toUsername ? form.elements.toUsername.value : form.dataset.to;
    document.getElementById('review-amount').textContent = amount;
    document.getElementById('review-total').textContent = amount;
    review.showModal();
  });
});
if (review) {
  document.getElementById('review-cancel').addEventListener('click', () => review.close());
  document.getElementById('review-confirm').addEventListener('click', event => {
    // Prevent repeated activation while the confirmed request is navigating.
    event.currentTarget.disabled = true;
    pendingForm.submit();
  });
  review.addEventListener('close', () => submitter?.focus());
}
