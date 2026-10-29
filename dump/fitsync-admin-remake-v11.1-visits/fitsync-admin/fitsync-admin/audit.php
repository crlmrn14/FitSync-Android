<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';
require_admin();

$log = array_reverse(db()->getReference('audit')->orderByKey()->limitToLast(200)->getValue() ?: [], true);

page_start('Audit log', 'audit');
?>
<div class="top"><div><h1>Audit <em>log</em></h1>
  <p class="sub">Who did what, and when. Showing the latest 200 events. Entries cannot be edited from this panel.</p></div></div>

<div class="card tw"><table>
  <thead><tr><th>When</th><th>Who</th><th>Action</th><th>Target</th><th>Details</th><th>IP</th></tr></thead>
  <tbody>
  <?php if (!$log): ?><tr><td colspan="6" class="m">No activity recorded yet.</td></tr><?php endif; ?>
  <?php foreach ($log as $a):
      $bad = preg_match('/failed|locked|denied|delete/', (string)($a['action'] ?? '')); ?>
    <tr>
      <td><?= date('M j, g:i:s A', (int)($a['at'] ?? 0)) ?></td>
      <td><?= e($a['who'] ?? '') ?></td>
      <td><span class="pill<?= $bad ? ' bad' : '' ?>"><?= e($a['action'] ?? '') ?></span></td>
      <td><?= e($a['target'] ?? '') ?></td>
      <td class="m"><?= e($a['detail'] ?? '') ?></td>
      <td class="m"><?= e($a['ip'] ?? '') ?></td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>
<?php page_end();
