---
alwaysApply: true
---
# Spring AI Project Rules

## Technology Stack
- Use Spring AI framework for AI integration
- Java version 25
- Spring Boot 4.1.0-SNAPSHOT
- Google Gemini AI integration for chat functionality

## Project Structure
- Controllers should be in `com.nexusai.platform.controller` package
- Use REST endpoints for chat functionality
- Implement proper error handling and validation
- Handle exceptions globally i.e Use ControllerAdvice to catch and handle exceptions
- Implement logging for debugging and monitoring
- Use lombok for code simplification

## AI Integration Requirements
- Integrate Google Gemini AI for chat responses
- Use Spring AI's GeminiChatModel or compatible client
- Configure API keys securely (use environment variables or application properties)
- Implement proper retry mechanisms for AI service calls

## Chat Endpoint Specifications
- Expose POST endpoint `/api/chat` for chat functionality
- Accept JSON request with message content
- Return JSON response with AI-generated content
- Include proper HTTP status codes and error messages
- Support conversation context if needed

## Security & Best Practices
- Never expose API keys in code
- Implement rate limiting for chat endpoints
- Use proper input validation and sanitization
- Follow Spring Boot security best practices
- Implement proper logging for debugging and monitoring

## Testing Requirements
- Write unit tests for controllers and services
- Test AI integration with mock responses
- Ensure proper error handling is tested
- Test edge cases and invalid inputs