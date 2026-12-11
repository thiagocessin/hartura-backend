# Idempotência da finalização

`POST /api/lists/{id}/complete` exige `Idempotency-Key`. O resultado é gravado
em `list_completion_idempotency` na mesma transação MongoDB que a compra, a
despensa e as listas. O `_id` é um hash da chave e do usuário; o índice `_id`
único impede duas transações com a mesma chave. Uma atualização condicional da
lista impede finalizações simultâneas com chaves diferentes.

A mesma chave e lista devolvem a resposta original. A mesma chave para outra
lista retorna 409. Uma disputa em andamento também pode retornar 409; a
requisição deve ser repetida com a mesma chave. Erros de transação cujo resultado
seja desconhecido não são tratados como sucesso: repita com a mesma chave para
consultar o resultado confirmado.

O registro é mantido por pelo menos 24 horas. O índice TTL o remove após esse
prazo, mas a limpeza do MongoDB é assíncrona; a chave pode continuar reservada
por mais tempo. Sem o índice TTL, a proteção continua funcionando, mas os
registros não expiram. Após a remoção, uma repetição não recebe mais a resposta
original; uma lista finalizada não pode ser finalizada de novo.

## Implantação

1. Pare todas as instâncias da versão anterior e aguarde o término das
   requisições. Não execute versões antigas e novas ao mesmo tempo: a versão
   anterior grava respostas no Redis antes do commit MongoDB.
2. No banco MongoDB **correto**, execute o conteúdo de
   `scripts/create-list-completion-ttl-index.js` pelo `mongosh` ou pelo editor
   MongoDB. O script cria a coleção, se necessário, e o índice TTL; não altera
   as demais coleções. Confira na saída `list_completion_expires_at` com
   `expireAfterSeconds: 0`. Confirme também o índice único padrão `_id_`.
3. Implante a nova versão. Ela consulta o MongoDB primeiro; para chaves antigas,
   lê o Redis e só devolve a resposta se a lista concluída e a compra correspondente
   estiverem confirmadas no MongoDB. Uma chave antiga `PROCESSING` ou uma
   resposta antiga que não possa ser confirmada retorna 409. Verifique a compra
   antes de tentar outra chave.
4. Teste em ambiente isolado: finalize uma lista com itens marcados e não
   marcados, repita a chamada com a mesma chave, confira resposta e quantidades,
   e tente uma chave diferente para a mesma lista. Não use dados reais para
   simular falhas ou concorrência.

Durante a transição, uma chave nova ainda exige Redis disponível para verificar
se existe uma chave antiga com o mesmo identificador. Respostas já registradas
no MongoDB podem ser repetidas mesmo com o Redis indisponível. Não apague as
chaves antigas do Redis manualmente.

## Testes de integração

Os testes `ListCompletionIntegrationTest` exigem replica set local e só aceitam
uma URI iniciada por `mongodb://127.0.0.1:` com nome de banco
`hartura_idempotency_test_*`. Eles limpam apenas as coleções de teste desse
banco. Defina `HARTURA_TEST_MONGODB_URI` com a URI local e execute:

```powershell
.\mvnw.cmd "-Dtest=ListCompletionServiceTest,ListCompletionIntegrationTest" test
```

Sem essa variável, os testes de integração são ignorados; testes unitários não
comprovam commit, rollback ou concorrência do MongoDB.
