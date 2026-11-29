pipeline {
    agent any

    // Variables comunes a todos los stages
    environment {
        IMAGEN  = 'TU_USUARIO_DOCKERHUB/international-fast-pay'   // reemplaza por tu usuario
        VERSION = "${env.BUILD_NUMBER}"                           // versión única por ejecución
    }

    stages {
        // Descarga el código del repositorio y la rama que dispararon el pipeline
        stage('Clonar repositorio') {
            steps {
                checkout scm
            }
        }

        // Construye la imagen a partir del Dockerfile
        stage('Construir imagen Docker') {
            steps {
                sh 'docker build -t $IMAGEN:$VERSION -t $IMAGEN:latest .'
            }
        }

        // Publica la imagen en Docker Hub usando credenciales guardadas en Jenkins,
        // para no escribir la contraseña en el código
        stage('Publicar imagen') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'dockerhub',
                                                  usernameVariable: 'DH_USER',
                                                  passwordVariable: 'DH_TOKEN')]) {
                    sh 'echo "$DH_TOKEN" | docker login -u "$DH_USER" --password-stdin'
                    sh 'docker push $IMAGEN:$VERSION'
                    sh 'docker push $IMAGEN:latest'
                }
            }
        }

        // ← NUEVO
        // Despliegue agnóstico: la imagen versionada queda lista para cualquier
        // entorno con contenedores. En la siguiente fase se despliega en Kubernetes.
        stage('Desplegar') {
            steps {
                echo "Imagen lista para desplegar: ${IMAGEN}:${VERSION}"
            }
        }
    }

    // ← NUEVO
    // Se ejecuta siempre al terminar, aunque algún stage falle:
    // cierra la sesión de Docker Hub para no dejar credenciales abiertas
    post {
        always {
            sh 'docker logout || true'
        }
    }
}