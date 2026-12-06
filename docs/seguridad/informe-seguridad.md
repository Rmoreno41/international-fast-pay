# Informe de seguridad: International Fast Pay

Laboratorio técnico, Actividad 1 – Fundamentos de DevOps.

> BORRADOR para revisión.

## 1. Alcance y herramientas

| Herramienta | Tipo de análisis | Qué revisa | Dónde corre |
|---|---|---|---|
| Gitleaks | Detección de secretos | Contraseñas, tokens y llaves en el código y en el historial | CI, primer paso |
| SonarCloud | Análisis estático (SAST) | Bugs, vulnerabilidades, *code smells*, duplicación y cobertura del código propio y de los archivos del repositorio | CI, después de las pruebas |
| Snyk | Análisis de composición (SCA) | Vulnerabilidades conocidas (CVE) en las librerías del `pom.xml`, incluidas las transitivas | CI, último paso |

Las tres bloquean el merge si encuentran un problema: el ruleset de `main` exige el CI en verde.

## 2. Resultados de SonarCloud

### Hallazgo: dependencia del pipeline referenciada por una etiqueta que se puede mover

- **Dónde:** `.github/workflows/ci.yml`, línea 18: `uses: gitleaks/gitleaks-action@v3`.
- **Resultado:** Quality Gate fallido en el PR #9, con *Security Rating C on New Code* (el Quality Gate exige A). Regla: *"Use full commit SHA hash for this dependency"*.
- **Riesgo:** en Git, una etiqueta como `v3` se puede mover a otro commit. Si el repositorio de la action fuera comprometido, la etiqueta podría apuntar a código malicioso que se ejecutaría en el CI con acceso a los secretos (`GITHUB_TOKEN`, `SONAR_TOKEN`, `SNYK_TOKEN`). Es un ataque de cadena de suministro; en marzo de 2025 ocurrió con la action `tj-actions/changed-files`.
- **Corrección:** fijar la action por el SHA completo del commit, que no se puede mover:

```yaml
uses: gitleaks/gitleaks-action@e0c47f4f8be36e29cdc102c57e68cb5cbf0e8d1e # v3.0.0
```

- **Resultado después de la corrección:** Quality Gate aprobado, 0 issues nuevos, 0 security hotspots.

![Quality Gate fallido](../capturas/14-sonarcloud-quality-gate-fallido.png)

![Quality Gate aprobado](../capturas/15-sonarcloud-quality-gate-aprobado.png)

La misma práctica se aplicó desde el inicio a la action de Snyk (`snyk/actions/setup@9adf32b... # v1.0.0`).

### Estado actual del proyecto en SonarCloud

| Métrica | Valor |
|---|---|
| Quality Gate | Passed |
| Issues abiertos | 0 |
| Duplicación | 0.0 % |
| Cobertura de pruebas | 100 % |
| Líneas de código | 138 |

![Overview de SonarCloud](../capturas/33-sonarcloud-overview-cobertura.png)

La cobertura del 100 % se explica porque la aplicación tiene un solo endpoint y una prueba que lo recorre completo. Indica qué líneas se ejecutan durante las pruebas, no qué tan buenas son las pruebas; a medida que el servicio crezca, conviene exigir un mínimo de cobertura en el Quality Gate y revisar también los casos de error.

## 3. Resultados de Snyk

### Antes: Quarkus 3.15.1

- **Dependencias analizadas:** 109.
- **Vulnerabilidades abiertas:** 46 (4 críticas y 42 altas).
- **Origen:** todas entran como dependencias transitivas de una sola dependencia declarada, `io.quarkus:quarkus-rest@3.15.1`.

| Librería | Versión | Llega por | Tipos de vulnerabilidad |
|---|---|---|---|
| Netty (codec, codec-http, codec-http2, handler, resolver-dns, codec-haproxy) | 4.1.111.Final | Vert.x → Quarkus | HTTP Request Smuggling, consumo de recursos sin límite (DoS), datos comprimidos maliciosos, validación de certificados, bucle infinito; 2 críticas |
| Jackson Core | 2.17.2 | Vert.x | Consumo de recursos sin límite, denegación de servicio |
| Vert.x (core y web) | 4.5.10 | Quarkus | Autorización incorrecta, archivos accesibles a terceros, validación de origen |
| Quarkus Vert.x HTTP | 3.15.1 | Quarkus REST | Autorización incorrecta, *path equivalence* |
| Quarkus Vert.x Utils | 3.15.1 | RESTEasy Reactive | Consumo de recursos sin límite |
| Parsson | 1.1.7 | Quarkus JSON-P | Consumo de recursos sin límite |
| Brotli4j | 1.16.0 | Netty → Quarkus | Escritura fuera de límites ("HTTP2Shell"); 2 críticas |

En una plataforma de pagos, las de *request smuggling* y autorización incorrecta son las más graves: podrían permitir que una petición se procese con permisos o en un contexto que no le corresponde.

El reporte completo está en [`snyk-reporte-inicial.txt`](snyk-reporte-inicial.txt).

### Corrección

Snyk recomendó actualizar Quarkus a 3.33.5. Se cambió una sola propiedad del `pom.xml`, `quarkus.platform.version`, que alimenta el BOM de Quarkus: así se actualizan de forma coherente todas las librerías de la plataforma (Netty, Vert.x, Jackson), en lugar de subir cada una por separado.

### Después: Quarkus 3.33.5

- **Dependencias analizadas:** 125. Son más que antes (109) porque después se agregó Micrometer para las métricas.
- **Vulnerabilidades altas y críticas:** 0. El paso de Snyk pasa en verde desde la ejecución #23 del CI.
- La versión corregida se desplegó en Kubernetes con el build #2 de Jenkins (imagen `rmoreno41/international-fast-pay:2`).

![Snyk sin vulnerabilidades altas ni críticas](../capturas/32-snyk-sin-vulnerabilidades.png)

Con `--severity-threshold=high`, Snyk solo reporta las vulnerabilidades altas y críticas. Las medias y bajas, si existen, no aparecen en este resultado.

## 4. Controles adicionales

### Mínimo privilegio para Jenkins

Jenkins despliega con la ServiceAccount `jenkins-deployer`, que solo puede leer y actualizar el Deployment y el Service de International Fast Pay en el namespace `default`. Comprobación con `kubectl auth can-i`:

| Acción | Resultado |
|---|---|
| Actualizar el Deployment de International Fast Pay | `yes` |
| Borrar el Deployment | `no` |
| Leer secretos del clúster | `no` |
| Listar pods del namespace `kube-system` | `Forbidden` |

*[Captura pendiente: salida de `auth can-i`]*

### Manejo de secretos

- Tokens de SonarCloud y Snyk en los secretos de GitHub; credenciales de Docker Hub y kubeconfig en las credenciales de Jenkins. Ninguno está en el código.
- El kubeconfig de Jenkins se borró del equipo después de cargarlo en Jenkins.
- Gitleaks bloquea cualquier secreto que se intente subir (comprobado en la entrega anterior, capturas 05 y 05b).

### Límites de recursos

El Deployment limita cada pod a 500m de CPU y 256Mi de memoria. Varias vulnerabilidades reportadas por Snyk eran de tipo *Allocation of Resources Without Limits*; los límites contienen el daño si una de ellas se explotara, porque un pod no puede consumir todos los recursos del nodo.

## 5. Recomendaciones de mejora

| Recomendación | Motivo |
|---|---|
| Escanear también la imagen Docker (Docker Scout o Trivy) | Snyk revisa el `pom.xml`, no el sistema operativo base de la imagen |
| Automatizar la revisión de dependencias (Dependabot o Renovate) | Las 46 vulnerabilidades se acumularon porque la versión de Quarkus no se actualizaba |
| Usar tokens con fecha de vencimiento en Snyk | El Auth Token clásico no vence; un token personal con vencimiento deja de servir solo si se filtra |
| Construir imágenes sin root ni socket de Docker en Jenkins (Kaniko o Buildah) | Hoy Jenkins corre como root con acceso al Docker del equipo |
| GitOps (Argo CD o Flux) | `deployment.yaml` tiene la imagen `:1`; si se aplica a mano, se despliega la versión vulnerable |
| Rotar cualquier credencial expuesta fuera del gestor de secretos | Un token compartido por un canal no seguro debe revocarse de inmediato |
