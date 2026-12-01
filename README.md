# Cofre de Senhas (IRRUPASS)

Gerenciador de senhas para Android (Kotlin + Jetpack Compose) desenvolvido como TCC. As senhas ficam cifradas no aparelho com AES-GCM, podem ser sincronizadas pelo Firebase sem que a nuvem consiga lê-las, e podem ser preenchidas automaticamente em outros apps pelo serviço de Autofill do Android.

- **minSdk** 26 · **targetSdk** 35
- **Stack:** Kotlin, Jetpack Compose (Material 3), AndroidX Biometric, Firebase Auth + Firestore, Credential Manager (login com Google)

## Modelo de segurança

O cofre usa **criptografia em envelope**:

```
senha do cofre ──PBKDF2-HMAC-SHA256 (120.000 iterações, salt 16 B)──► KEK
DEK (chave aleatória de 256 bits) ──AES-GCM com a KEK──► wrappedDek
lista de senhas (JSON) ──AES-GCM com o DEK──► blob do cofre
```

- O **DEK** (chave que cifra os dados) nunca é gravado em claro, nem no aparelho nem na nuvem. Só o `wrappedDek` é salvo.
- Trocar a senha só re-embrulha o DEK. O cofre não precisa ser cifrado de novo.
- O AES-GCM autentica os dados: senha errada ou blob adulterado geram erro (`AEADBadTagException`) em vez de lixo.
- **Biometria:** uma chave AES-256 fica no **Android Keystore** (hardware seguro), exige autenticação do usuário e é invalidada quando uma nova digital é cadastrada. Ela embrulha uma segunda cópia do DEK, que é liberada pelo `BiometricPrompt`.
- **Nuvem:** o Firestore (`cofres/{uid}`) recebe somente `blob`, `salt` e `wrappedDek`. Sem a senha do cofre, os dados são ilegíveis.

## Estrutura do código

Todo o código-fonte está em `app/src/main/java/com/example/cofresenhas/`.

| Arquivo | Responsabilidade |
|---|---|
| `CryptoManager.kt` | Núcleo criptográfico: `generateSalt`, `deriveKey` (PBKDF2), `encrypt`/`decrypt` (AES-GCM, saída = IV + cifra + tag), `wrapDek`/`unwrapDek`. |
| `KeystoreManager.kt` | Cria e usa a chave biométrica no Android Keystore (`createKey`, `getEncryptCipher`, `getDecryptCipher`, `deleteKey`). |
| `VaultStore.kt` | Persistência local em `SharedPreferences`: blob cifrado, salt, wrappedDek, envelope biométrico e dados da conta. Também converte entre entradas e JSON (`entriesToJson`/`jsonToEntries`). |
| `PasswordEntry.kt` | Modelo de uma credencial: `id`, `service`, `username`, `password`. |
| `VaultViewModel.kt` | Regras do app: login/cadastro no Firebase (e-mail/senha e Google), recuperação de senha, criação e desbloqueio do cofre, troca de senha, adicionar/remover entradas, sincronização (`syncUp`/`syncDown`), migração de formatos antigos do cofre e gerador de senhas (`generatePassword`). |
| `MainActivity.kt` | Interface em Compose: telas de autenticação, sincronização, bloqueio e cofre aberto, além dos diálogos de nova entrada e configurações. Também cuida dos prompts de biometria e do login com Google. |
| `CofreAutofillService.kt` | Serviço de Autofill do Android. Ao detectar campos de login, oferece "Cofre de Senhas — desbloquear", que exige autenticação antes de preencher. |
| `AutofillParser.kt` | Encontra os campos de usuário e senha na tela de outro app ou site (por `autofillHints`, `inputType` e heurística de texto) e captura o pacote e o domínio. |
| `AutofillAuthActivity.kt` | Desbloqueia o cofre (por senha ou biometria) durante o Autofill, filtra as entradas pelo app ou domínio e devolve os datasets para preenchimento. |
| `BenchmarkActivity.kt` | Mede o desempenho de AES-128/192/256 com dados de 1 KB a 1 MB (100 repetições, com aquecimento) e exporta `benchmark_aes.csv`. |
| `SecurityTestActivity.kt` | Ensaios de segurança automatizados: ida e volta, senha incorreta, adulteração do blob etc., usando um cofre fictício. |

Fora do app:

- `benchmark/plot_benchmark.py`: gera os gráficos do capítulo de Resultados a partir do `benchmark_aes.csv` (requer `pandas` e `matplotlib`).

## Fluxo de uso

1. **Conta:** entrar com e-mail/senha ou Google (Firebase Auth).
2. **Cofre:** criar a senha do cofre. Isso gera o DEK e salva o `wrappedDek`.
3. **Desbloqueio:** pela senha do cofre ou, se ativada, pela biometria.
4. **Uso:** adicionar, copiar e excluir credenciais, ou gerar senhas fortes. Cada alteração é cifrada e enviada ao Firestore.
5. **Autofill:** ative em *Configurações do Android › Serviço de preenchimento automático › Cofre de Senhas*.

## Como rodar

1. Abra o projeto no Android Studio.
2. Coloque o seu `app/google-services.json` (de um projeto Firebase com Auth e Firestore habilitados).
3. Execute em um aparelho ou emulador com Android 8.0 (API 26) ou superior. Para usar a biometria, é preciso ter uma digital ou rosto cadastrado.

### Gerar os gráficos do benchmark

```bash
# copie benchmark_aes.csv do aparelho (Android/data/com.example.cofresenhas/files/) para benchmark/
cd benchmark
pip install pandas matplotlib
python plot_benchmark.py
```

## Limitações conhecidas

- O salvamento automático de novas senhas pelo Autofill (`onSaveRequest`) não está implementado e fica como trabalho futuro.
