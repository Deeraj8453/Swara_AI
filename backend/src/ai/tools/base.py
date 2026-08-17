import abc

class BaseTool(abc.ABC):
    """
    Abstract base class for all tools in Phase 5.
    Every tool must implement name, schema, and execute().
    """
    
    @property
    @abc.abstractmethod
    def name(self) -> str:
        """The name of the tool, used by the LLM to call it."""
        pass
        
    @property
    @abc.abstractmethod
    def schema(self) -> dict:
        """
        JSON schema representing the arguments the tool accepts.
        Used to bind the tool to the LLM.
        """
        pass
        
    @abc.abstractmethod
    async def execute(self, **kwargs) -> str:
        """
        Executes the tool with the given arguments and returns a string result.
        The result MUST be returned as a string so it can be injected into the prompt.
        """
        pass
